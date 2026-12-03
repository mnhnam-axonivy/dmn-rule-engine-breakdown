package com.axonivy.utils.rule.engine.engine.internal;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import com.axonivy.utils.rule.engine.engine.EngineKind;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineTimeoutException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineUnreachableException;

import ch.ivyteam.ivy.environment.Ivy;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** Calls the engine at RuleEngine.Url through the Ivy REST client ruleEngine: tracing, TLS and auth come with it. */
public final class RemoteCalls {

  static final String REST_CLIENT = "ruleEngine";
  private static final Duration MAX_CONNECT_TIMEOUT = Duration.ofSeconds(5);

  interface Paths {
    String VALIDATE = "jitdmn/validate";
    String EVALUATE = "jitdmn/dmnresult";
    String MODEL_RESULT = "dmnresult";
  }

  private interface Headers {
    String REQUESTED_BY = "X-Requested-By";
    String REQUESTED_BY_IVY = "ivy";
  }

  private interface JerseyProperties {
    String CONNECT_TIMEOUT = "jersey.config.client.connectTimeout";
    String READ_TIMEOUT = "jersey.config.client.readTimeout";
  }

  private interface Errors {
    String TIMEOUT = "The DMN engine at %s did not answer in time: %s";
    String ABORTED = "The call to the DMN engine at %s was aborted.";
    String FAILED = "The call to the DMN engine at %s failed: %s";
    String UNREACHABLE = "The DMN engine is not reachable at %s. Check the variable RuleEngine.Url and that the "
        + "engine is running.";
    String UNREADABLE_MODEL = "The DMN engine cannot read the model: %s";
    String ANSWER = "The DMN engine at %s answered with HTTP %d%s";
  }

  /** A JIT executor validates it; a decision service has no such endpoint. */
  private static final String PROBE = "<definitions xmlns=\"https://www.omg.org/spec/DMN/20230324/MODEL/\" "
      + "id=\"_probe\" name=\"probe\" namespace=\"urn:axonivy:rule-engine:probe\"/>";

  private static final int BAD_REQUEST = 400;
  private static final int UNAUTHORIZED = 401;
  private static final int FORBIDDEN = 403;
  private static final int NOT_FOUND = 404;
  private static final int METHOD_NOT_ALLOWED = 405;

  private final String url;
  private final int connectTimeoutMillis;
  private final int readTimeoutMillis;

  public RemoteCalls(String url, Duration timeout) {
    this.url = url.trim();
    this.readTimeoutMillis = millis(timeout);
    this.connectTimeoutMillis = millis(timeout.compareTo(MAX_CONNECT_TIMEOUT) < 0 ? timeout : MAX_CONNECT_TIMEOUT);
  }

  public String url() {
    return url;
  }

  public EngineKind kind() {
    int status = call(() -> {
      try (Response response = request(target(Paths.VALIDATE)).post(Entity.entity(PROBE, MediaType.APPLICATION_XML_TYPE))) {
        return response.getStatus();
      }
    });
    if (status >= 200 && status < 300) {
      return EngineKind.EXTERNAL_JIT;
    }
    if (status == NOT_FOUND || status == METHOD_NOT_ALLOWED) {
      return EngineKind.EXTERNAL_RUNTIME;
    }
    throw answer(status, null);
  }

  /** Encodes each segment, e.g. a model name with blanks. */
  WebTarget target(String... path) {
    WebTarget target = Ivy.rest().client(REST_CLIENT);
    for (String segment : path) {
      target = target.path(segment);
    }
    return target;
  }

  Invocation.Builder request(WebTarget target) {
    return target.request(MediaType.APPLICATION_JSON)
        // replaces the placeholder Url of rest-clients.yaml
        .property(RuntimeUrlFeature.BASE_URI, url)
        .property(JerseyProperties.CONNECT_TIMEOUT, connectTimeoutMillis)
        .property(JerseyProperties.READ_TIMEOUT, readTimeoutMillis)
        // CSRF header required by Ivy REST services, e.g. the test mocks
        .header(Headers.REQUESTED_BY, Headers.REQUESTED_BY_IVY);
  }

  <T> T call(Supplier<T> call) {
    try {
      return call.get();
    } catch (WebApplicationException ex) {
      Response response = ex.getResponse();
      throw answer(response.getStatus(), response.hasEntity() ? response.readEntity(String.class) : null);
    } catch (ProcessingException ex) {
      throw failure(ex);
    }
  }

  /** The JIT executor answers 400 for a model it cannot read. */
  RuleEngineApiException answer(int status, String body) {
    String text = body == null ? "" : body.strip();
    if (status == BAD_REQUEST) {
      return new RuleEngineApiException(status, RuleEngineApiException.INVALID_MODEL,
          Errors.UNREADABLE_MODEL.formatted(text), null, null);
    }
    String code = status == UNAUTHORIZED || status == FORBIDDEN ? RuleEngineApiException.UNAUTHORIZED : RuleEngineApiException.UNKNOWN;
    return new RuleEngineApiException(status, code,
        Errors.ANSWER.formatted(url, status, text.isEmpty() || text.startsWith("<") ? "" : ": " + text), null, null);
  }

  private RuntimeException failure(Exception ex) {
    for (Throwable cause = ex; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
      if (cause instanceof RuleEngineException known) {
        return known;
      }
      if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException
          || cause instanceof TimeoutException) {
        // a connect timeout: nobody is there
        if (String.valueOf(cause.getMessage()).toLowerCase().contains("connect")) {
          return unreachable(ex);
        }
        return new RuleEngineTimeoutException(Errors.TIMEOUT.formatted(url, cause.getMessage()), ex);
      }
      if (cause instanceof ConnectException || cause instanceof UnknownHostException
          || cause instanceof NoRouteToHostException || cause instanceof UnresolvedAddressException) {
        return unreachable(ex);
      }
      if (cause instanceof InterruptedException) {
        Thread.currentThread().interrupt();
        return new RuleEngineTimeoutException(Errors.ABORTED.formatted(url), ex);
      }
    }
    return new RuleEngineException(Errors.FAILED.formatted(url, ex.getMessage()), ex);
  }

  private RuleEngineUnreachableException unreachable(Exception ex) {
    return new RuleEngineUnreachableException(Errors.UNREACHABLE.formatted(url), ex);
  }

  private static int millis(Duration duration) {
    return (int) Math.min(Integer.MAX_VALUE, Math.max(1, duration.toMillis()));
  }
}
