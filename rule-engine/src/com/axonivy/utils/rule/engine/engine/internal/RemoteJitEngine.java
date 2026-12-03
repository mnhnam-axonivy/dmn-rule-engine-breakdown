package com.axonivy.utils.rule.engine.engine.internal;

import java.util.List;
import java.util.Map;

import com.axonivy.utils.rule.engine.engine.DmnEngine;
import com.axonivy.utils.rule.engine.engine.DmnResult;
import com.axonivy.utils.rule.engine.engine.entity.Message;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.GenericType;
import jakarta.ws.rs.core.MediaType;

/** A KIE JIT runner container: compiles the DMN file of each call and keeps nothing. */
public final class RemoteJitEngine implements DmnEngine {

  private final RemoteCalls calls;

  public RemoteJitEngine(RemoteCalls calls) {
    this.calls = calls;
  }

  @Override
  public List<Message> validate(String dmn) {
    var body = Entity.entity(dmn == null ? "" : dmn, MediaType.APPLICATION_XML_TYPE);
    return KieJson.messages(calls.call(() -> calls.request(calls.target(RemoteCalls.Paths.VALIDATE))
        .post(body, new GenericType<List<KieJson.Finding>>() {})));
  }

  @Override
  public DmnResult evaluate(String dmn, Map<String, Object> input) {
    var body = Entity.json(new KieJson.JitRequest(dmn, input == null ? Map.of() : input));
    return KieJson.toResult(calls.call(() -> calls.request(calls.target(RemoteCalls.Paths.EVALUATE))
        .post(body, KieJson.Result.class)));
  }
}
