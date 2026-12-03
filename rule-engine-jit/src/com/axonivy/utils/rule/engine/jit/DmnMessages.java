package com.axonivy.utils.rule.engine.jit;

import java.util.List;

import org.kie.api.builder.Message.Level;
import org.kie.dmn.api.core.DMNMessage;

import com.axonivy.utils.rule.engine.engine.entity.Message;

public final class DmnMessages {

  private interface EngineTexts {
    String PREFIX = "DMN: ";
    String NO_FILE = "of DMN file: null - ";
    String READABLE_NO_FILE = "of the DMN file: ";
  }

  private DmnMessages() {}

  public static List<Message> of(List<DMNMessage> messages) {
    return messages.stream().map(DmnMessages::message).distinct().toList();
  }

  /** Strips the engine's prefix and its "null" file name. */
  public static String readable(String text) {
    if (text == null) {
      return "";
    }
    String readable = text.strip();
    if (readable.startsWith(EngineTexts.PREFIX)) {
      readable = readable.substring(EngineTexts.PREFIX.length());
    }
    return readable.replace(EngineTexts.NO_FILE, EngineTexts.READABLE_NO_FILE);
  }

  private static Message message(DMNMessage message) {
    return new Message(severity(message.getLevel()), readable(message.getText()),
        message.getMessageType() == null ? null : message.getMessageType().name(), message.getSourceId());
  }

  private static String severity(Level level) {
    return switch (level) {
      case WARNING -> Message.WARN;
      case INFO -> Message.INFO;
      case null, default -> Message.ERROR;
    };
  }
}
