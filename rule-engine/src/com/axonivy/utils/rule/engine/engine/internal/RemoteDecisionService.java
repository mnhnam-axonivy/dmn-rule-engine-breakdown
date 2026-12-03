package com.axonivy.utils.rule.engine.engine.internal;

import java.util.Map;

import com.axonivy.utils.rule.engine.engine.DecisionService;
import com.axonivy.utils.rule.engine.engine.DmnResult;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** A KIE decision service on Quarkus: <code>POST /{model}/dmnresult</code>, by the definitions name of the model. */
public final class RemoteDecisionService implements DecisionService {

  private interface Errors {
    String NO_MODEL = "The DMN engine at %s holds no model '%s': build it with the .dmn file of the project.";
  }

  private static final int OK = 200;
  private static final int NOT_FOUND = 404;
  private static final int SERVER_ERROR = 500;

  private final RemoteCalls calls;

  public RemoteDecisionService(RemoteCalls calls) {
    this.calls = calls;
  }

  @Override
  public DmnResult evaluate(String model, Map<String, Object> input) {
    var body = Entity.json(input == null ? Map.of() : input);
    return calls.call(() -> {
      try (Response response = calls.request(calls.target(model, RemoteCalls.Paths.MODEL_RESULT)).post(body)) {
        int status = response.getStatus();
        if (status == OK) {
          return KieJson.toResult(response.readEntity(KieJson.Result.class));
        }
        // the service answers 500 with the whole result if any decision failed, e.g. for want of an input that
        // only another decision needs: the caller decides whether the decision it asked for counts
        if (status == SERVER_ERROR && MediaType.APPLICATION_JSON_TYPE.isCompatible(response.getMediaType())) {
          response.bufferEntity();
          KieJson.Result result = response.readEntity(KieJson.Result.class);
          if (result != null && result.decisionResults() != null) {
            return KieJson.toResult(result);
          }
        }
        if (status == NOT_FOUND) {
          throw RuleEngineApiException.notFound(RuleEngineApiException.MODEL_NOT_FOUND,
              Errors.NO_MODEL.formatted(calls.url(), model));
        }
        throw calls.answer(status, response.hasEntity() ? response.readEntity(String.class) : null);
      }
    });
  }
}
