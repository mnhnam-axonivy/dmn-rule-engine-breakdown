package com.axonivy.utils.rule.engine.test.mock;

import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;

import ch.ivyteam.ivy.environment.Ivy;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** JIT runner mock over HTTP, answering through {@link MockDmnEngine}. */
@Path(MockJitRunner.PATH)
@PermitAll // the connector calls without an Ivy session
public class MockJitRunner {

  public static final String PATH = "jitRunnerMock";
  private static final ObjectMapper MAPPER = JsonMapper.builder().build();

  public static String url() {
    return Ivy.rest().client(PATH).getUri().toASCIIString();
  }

  @GET
  @Path("q/health/ready")
  @Produces(MediaType.APPLICATION_JSON)
  public Response ready() {
    return json("{\"status\":\"UP\"}");
  }

  @POST
  @Path("jitdmn/validate")
  @Consumes(MediaType.APPLICATION_XML)
  @Produces(MediaType.APPLICATION_JSON)
  public Response validate(String dmn) {
    try {
      return json(MockDmnEngine.validateJson(dmn));
    } catch (RuleEngineApiException ex) {
      return unreadable(ex);
    }
  }

  @POST
  @Path("jitdmn/dmnresult")
  @Consumes(MediaType.APPLICATION_JSON)
  @Produces(MediaType.APPLICATION_JSON)
  public Response evaluate(String body) {
    JsonNode request = MAPPER.readTree(body);
    try {
      return json(MockDmnEngine.evaluateJson(request.get("model").asString(), request.get("context")));
    } catch (RuleEngineApiException ex) {
      return unreadable(ex);
    }
  }

  private static Response json(String json) {
    return Response.ok(json, MediaType.APPLICATION_JSON).build();
  }

  /** Like the JIT runner: 400 for a file it cannot read. */
  private static Response unreadable(RuleEngineApiException ex) {
    return Response.status(Response.Status.BAD_REQUEST).type(MediaType.TEXT_PLAIN).entity(ex.getMessage()).build();
  }
}
