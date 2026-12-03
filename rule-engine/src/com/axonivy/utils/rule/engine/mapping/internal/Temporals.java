package com.axonivy.utils.rule.engine.mapping.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.Temporal;
import java.util.Optional;
import java.util.function.Function;

import com.axonivy.utils.rule.engine.mapping.DmnType;

import ch.ivyteam.ivy.scripting.objects.Date;
import ch.ivyteam.ivy.scripting.objects.DateTime;
import ch.ivyteam.ivy.scripting.objects.Time;

/**
 * Dates and times between process data and the DMN engine. The engine takes and gives them as ISO texts:
 * <code>2026-01-15</code>, <code>10:30:00</code>, <code>2026-01-15T10:30:00</code>. A date and time is local to the
 * time zone of the Axon Ivy Engine; a result with an offset or a zone is moved to that time zone.
 *
 * <p>A value gives the parts it has: a date and time gives its date to a date and its time to a time; a date is a date
 * and time at midnight. A time has no date to give.</p>
 */
public final class Temporals {

  private Temporals() {}

  /**
   * @param value a value of the process data
   * @return the value as a LocalDate, a LocalTime or a LocalDateTime; empty if it is no date or time, also for a text
   */
  public static Optional<Temporal> of(Object value) {
    return Optional.ofNullable(switch (value) {
      case null -> null;
      case Date date -> LocalDate.of(date.getYear(), date.getMonth(), date.getDay());
      case DateTime dateTime -> LocalDateTime.of(dateTime.getYear(), dateTime.getMonth(), dateTime.getDay(),
          dateTime.getHours(), dateTime.getMinutes(), dateTime.getSeconds());
      case Time time -> LocalTime.of(time.getHours(), time.getMinutes(), time.getSeconds());
      case java.util.Date date -> LocalDateTime.ofInstant(Instant.ofEpochMilli(date.getTime()), zone());
      case LocalDate date -> date;
      case LocalTime time -> time;
      case LocalDateTime dateTime -> dateTime;
      case ZonedDateTime dateTime -> dateTime.withZoneSameInstant(zone()).toLocalDateTime();
      case OffsetDateTime dateTime -> dateTime.atZoneSameInstant(zone()).toLocalDateTime();
      case OffsetTime time -> time.toLocalTime();
      default -> null;
    });
  }

  /**
   * @param text a date or time of a result, e.g. <code>2026-02-14</code> or <code>2026-01-15T10:30:00+01:00</code>
   * @return the value as a LocalDate, a LocalTime or a LocalDateTime; empty if the text is no ISO date or time
   */
  public static Optional<Temporal> parse(String text) {
    return parsed(text, LocalDate::parse)
        .or(() -> parsed(text, LocalTime::parse))
        .or(() -> parsed(text, LocalDateTime::parse))
        .or(() -> parsed(text, Temporals::zonedToLocal))
        .or(() -> parsed(text, value -> OffsetTime.parse(value).toLocalTime()));
  }

  /**
   * @param type a date, a time or a date and time
   * @return the value as the DMN engine takes the type, an ISO text; empty if the value lacks a part the type needs
   */
  public static Optional<String> toJson(Temporal value, DmnType type) {
    return switch (type) {
      case DATE -> date(value).map(DateTimeFormatter.ISO_LOCAL_DATE::format);
      case TIME -> time(value).map(DateTimeFormatter.ISO_LOCAL_TIME::format);
      case DATE_AND_TIME -> dateTime(value).map(DateTimeFormatter.ISO_LOCAL_DATE_TIME::format);
      default -> Optional.empty();
    };
  }

  /**
   * @param target the class of a field, e.g. Date or LocalDateTime
   * @return the value in that class; empty if it is no date or time class, or the value lacks a part it needs
   */
  public static Optional<Object> toField(Temporal value, Class<?> target) {
    if (target == Date.class) {
      return date(value).map(date -> new Date(date.getYear(), date.getMonthValue(), date.getDayOfMonth()));
    }
    if (target == DateTime.class) {
      return dateTime(value).map(dateTime -> new DateTime(dateTime.getYear(), dateTime.getMonthValue(),
          dateTime.getDayOfMonth(), dateTime.getHour(), dateTime.getMinute(), dateTime.getSecond()));
    }
    if (target == Time.class) {
      return time(value).map(time -> new Time(time.getHour(), time.getMinute(), time.getSecond()));
    }
    if (target == java.util.Date.class) {
      return dateTime(value).map(dateTime -> java.util.Date.from(dateTime.atZone(zone()).toInstant()));
    }
    if (target == LocalDate.class) {
      return date(value).map(Object.class::cast);
    }
    if (target == LocalTime.class) {
      return time(value).map(Object.class::cast);
    }
    if (target == LocalDateTime.class) {
      return dateTime(value).map(Object.class::cast);
    }
    return Optional.empty();
  }

  private static Optional<LocalDate> date(Temporal value) {
    return switch (value) {
      case LocalDate date -> Optional.of(date);
      case LocalDateTime dateTime -> Optional.of(dateTime.toLocalDate());
      default -> Optional.empty();
    };
  }

  private static Optional<LocalTime> time(Temporal value) {
    return switch (value) {
      case LocalTime time -> Optional.of(time);
      case LocalDateTime dateTime -> Optional.of(dateTime.toLocalTime());
      default -> Optional.empty();
    };
  }

  private static Optional<LocalDateTime> dateTime(Temporal value) {
    return switch (value) {
      case LocalDateTime dateTime -> Optional.of(dateTime);
      case LocalDate date -> Optional.of(date.atStartOfDay());
      default -> Optional.empty();
    };
  }

  /** An offset, e.g. <code>+01:00</code>, and a zone, e.g. <code>[Europe/Zurich]</code>, are both read. */
  private static LocalDateTime zonedToLocal(String text) {
    return ZonedDateTime.parse(text).withZoneSameInstant(zone()).toLocalDateTime();
  }

  private static Optional<Temporal> parsed(String text, Function<String, Temporal> parser) {
    try {
      return Optional.of(parser.apply(text));
    } catch (DateTimeParseException ex) {
      return Optional.empty();
    }
  }

  private static ZoneId zone() {
    return ZoneId.systemDefault();
  }
}
