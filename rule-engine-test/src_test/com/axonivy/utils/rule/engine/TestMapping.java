package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.mapping.DmnType;
import com.axonivy.utils.rule.engine.mapping.FieldLocator;
import com.axonivy.utils.rule.engine.mapping.MappedType;
import com.axonivy.utils.rule.engine.mapping.ValueConverter;
import com.axonivy.utils.rule.engine.mapping.internal.BeanProperties;
import com.axonivy.utils.rule.engine.test.Address;
import com.axonivy.utils.rule.engine.test.Customer;
import com.axonivy.utils.rule.engine.test.Recommendation;
import com.axonivy.utils.rule.engine.test.Segment;
import com.axonivy.utils.rule.engine.test.TestData;

import ch.ivyteam.ivy.environment.IvyTest;
import ch.ivyteam.ivy.scripting.objects.Date;
import ch.ivyteam.ivy.scripting.objects.DateTime;
import ch.ivyteam.ivy.scripting.objects.Duration;
import ch.ivyteam.ivy.scripting.objects.Time;

/**
 * Mapping between Ivy data classes and DMN: the types, their values, the fields a mapping names, and fields by name.
 */
@IvyTest
class TestMapping {

  /** The values of the type mapping: a text, a number, a truth value, a date, a time and a date and time. */
  @Test
  void typesOfProcessData_andTheirDmnTypes() throws Exception {
    assertThat(DmnType.ofJava(String.class)).contains(DmnType.STRING);
    assertThat(List.of(Boolean.class, boolean.class)).allMatch(type -> DmnType.ofJava(type).orElseThrow() == DmnType.BOOLEAN);
    assertThat(List.of(Number.class, Integer.class, Long.class, Double.class, Float.class, BigDecimal.class, int.class,
        double.class)).allMatch(type -> DmnType.ofJava(type).orElseThrow() == DmnType.NUMBER);
    assertThat(List.of(Date.class, LocalDate.class)).allMatch(type -> DmnType.ofJava(type).orElseThrow() == DmnType.DATE);
    assertThat(List.of(Time.class, LocalTime.class)).allMatch(type -> DmnType.ofJava(type).orElseThrow() == DmnType.TIME);
    assertThat(List.of(DateTime.class, java.util.Date.class, LocalDateTime.class))
        .allMatch(type -> DmnType.ofJava(type).orElseThrow() == DmnType.DATE_AND_TIME);
    assertThat(List.of(Duration.class, Segment.class, Customer.class, Object.class,
        TestData.class.getMethod("getLabels").getGenericReturnType()))
        .as("a duration and an enum are not supported; a data class and a list are no value, see MappedType")
        .allMatch(type -> DmnType.ofJava(type).isEmpty());

    assertThat(DmnType.ofDmn("number")).contains(DmnType.NUMBER);
    assertThat(DmnType.ofDmn("date and time")).as("as DMN names it").contains(DmnType.DATE_AND_TIME);
    assertThat(DmnType.ofDmn("dateTime")).as("as DMN 1.1 named it").contains(DmnType.DATE_AND_TIME);
    assertThat(DmnType.NUMBER.ivyType()).as("what the mask requires of process data").isEqualTo(Number.class);
    assertThat(DmnType.DATE.ivyType()).as("a Date and a LocalDate fit a date: the mask requires neither").isNull();
    assertThat(List.of("structure", "list of number", "Any", "days and time duration"))
        .allMatch(type -> DmnType.ofDmn(type).isEmpty());
    assertThat(DmnType.ofDmn(null)).as("no type is not supported either").isEmpty();
  }

  /** An input follows the type the model declares: dates and times as ISO texts, a data class as its components. */
  @Test
  void valuesOfProcessData_goToTheDmnEngineAsTheirTypeSays() {
    assertThat(ValueConverter.toJson("Gold", value(DmnType.STRING))).isEqualTo("Gold");
    assertThat(ValueConverter.toJson(new BigDecimal("1.50"), value(DmnType.NUMBER))).isEqualTo(new BigDecimal("1.50"));
    assertThat(ValueConverter.toJson(true, value(DmnType.BOOLEAN))).isEqualTo(true);
    assertThat(ValueConverter.toJson(null, value(DmnType.DATE))).isNull();

    assertThat(ValueConverter.toJson(new Date(2026, 1, 5), value(DmnType.DATE))).isEqualTo("2026-01-05");
    assertThat(ValueConverter.toJson(LocalDate.of(2026, 1, 5), value(DmnType.DATE))).isEqualTo("2026-01-05");
    assertThat(ValueConverter.toJson(new Time(7, 5, 9), value(DmnType.TIME))).isEqualTo("07:05:09");
    assertThat(ValueConverter.toJson(new DateTime(2026, 11, 14, 8, 15, 30), value(DmnType.DATE_AND_TIME)))
        .isEqualTo("2026-11-14T08:15:30");
    assertThat(ValueConverter.toJson(new DateTime(2026, 11, 14, 8, 15, 30), value(DmnType.DATE)))
        .as("a date and time gives its date").isEqualTo("2026-11-14");
    assertThat(ValueConverter.toJson(new Date(2026, 1, 5), value(DmnType.DATE_AND_TIME)))
        .as("a date is a date and time at midnight").isEqualTo("2026-01-05T00:00:00");
    var noon = java.util.Date.from(LocalDateTime.of(2026, 3, 1, 12, 0).atZone(ZoneId.systemDefault()).toInstant());
    assertThat(ValueConverter.toJson(noon, value(DmnType.DATE_AND_TIME))).as("in the time zone of the engine")
        .isEqualTo("2026-03-01T12:00:00");

    var address = structure("tAddress", "city", value(DmnType.STRING));
    var customer = structure("tCustomer", "name", value(DmnType.STRING), "birthday", value(DmnType.DATE),
        "tags", new MappedType.ListOf(value(DmnType.STRING)), "address", address);
    assertThat(ValueConverter.toJson(TestBusinessRuleTask.sampleData().getCustomer(), customer))
        .as("the components the structure declares, from the fields of the same names; no segment, no age")
        .isEqualTo(Map.of("name", "Jane Doe", "birthday", "1985-03-07", "tags", List.of("vip", "newsletter"),
            "address", Map.of("city", "Zug")));
    assertThat(ValueConverter.toJson(List.of(new Address()), new MappedType.ListOf(address)))
        .as("a field that is not set is null").isEqualTo(List.of(nullValued("city")));

    var node = new MappedType.Structure("tNode");
    node.addComponent("name", value(DmnType.STRING));
    node.addComponent("next", node);
    assertThat(node.signature()).as("a structure that contains itself").isEqualTo("structure(name: string, next: tNode)");
    var next = nullValued("next");
    next.put("name", "b");
    assertThat(ValueConverter.toJson(Map.of("name", "a", "next", Map.of("name", "b")), node))
        .isEqualTo(Map.of("name", "a", "next", next));
  }

  /** The model declares one type, the process data has another: the message says where. */
  @Test
  void valueThatDoesNotFitItsType_isRefusedWhereItIs() {
    assertThatThrownBy(() -> ValueConverter.toJson(7, value(DmnType.STRING))).isInstanceOfSatisfying(
        ValueConverter.WrongType.class, wrong -> assertThat(List.of(wrong.path(), wrong.declared(), wrong.actual()))
            .containsExactly("", "string", "Integer"))
        .hasMessage("the model declares a string, but the value has the type Integer");
    assertThatThrownBy(() -> ValueConverter.toJson("2026-01-05", value(DmnType.DATE))).as("a text is no date")
        .isInstanceOf(ValueConverter.WrongType.class);
    assertThatThrownBy(() -> ValueConverter.toJson(new Time(7, 5, 9), value(DmnType.DATE))).as("a time has no date")
        .isInstanceOf(ValueConverter.WrongType.class);
    assertThatThrownBy(() -> ValueConverter.toJson(Segment.GOLD, value(DmnType.STRING))).as("an enum is no text")
        .hasMessageEndingWith("the value has the type Segment");
    assertThatThrownBy(() -> ValueConverter.toJson("Gold", structure("tAddress", "city", value(DmnType.STRING))))
        .hasMessage("the model declares a structure, but the value has the type String");
    assertThatThrownBy(() -> ValueConverter.toJson(List.of("a", 7), new MappedType.ListOf(value(DmnType.STRING))))
        .hasMessage("the model declares a string in '[1]', but the value has the type Integer");
    assertThatThrownBy(() -> ValueConverter.toJson(Map.of("birthday", "1985-03-07"),
        structure("tCustomer", "birthday", value(DmnType.DATE))))
        .hasMessage("the model declares a date in 'birthday', but the value has the type String");
    assertThatThrownBy(() -> ValueConverter.toJson(new Address(), structure("tAddress", "zip", value(DmnType.STRING))))
        .isNotInstanceOf(ValueConverter.WrongType.class)
        .hasMessage("the data class Address has no field 'zip' in 'zip'");
  }

  @Test
  void resultsOfADecision_becomeValuesOfTheField() throws Exception {
    assertThat(ValueConverter.fromJson("Gold", String.class)).isEqualTo("Gold");
    assertThat(ValueConverter.fromJson(true, Boolean.class)).isEqualTo(true);
    assertThat(ValueConverter.fromJson(new BigDecimal("3"), Integer.class)).isEqualTo(3);
    assertThat(ValueConverter.fromJson(new BigDecimal("3.5"), Double.class)).isEqualTo(3.5);
    assertThat(ValueConverter.fromJson(7, BigDecimal.class)).isEqualTo(new BigDecimal("7"));
    assertThat(ValueConverter.fromJson(new BigDecimal("3.0"), Number.class)).as("Ivy Number").isEqualTo(3);
    assertThat(ValueConverter.fromJson(new BigDecimal("3.25"), Number.class)).isEqualTo(3.25);
    assertThat(ValueConverter.fromJson(null, Integer.class)).isNull();

    // dates and times come as ISO texts: each field gets them in its own type
    assertThat(ValueConverter.fromJson("2026-12-24", Date.class)).isEqualTo(new Date(2026, 12, 24));
    assertThat(ValueConverter.fromJson("2026-12-24", LocalDate.class)).isEqualTo(LocalDate.of(2026, 12, 24));
    assertThat(ValueConverter.fromJson("18:30:00", Time.class)).isEqualTo(new Time(18, 30, 0));
    assertThat(ValueConverter.fromJson("18:30:00", LocalTime.class)).isEqualTo(LocalTime.of(18, 30));
    assertThat(ValueConverter.fromJson("2026-12-24T18:30:00", DateTime.class))
        .isEqualTo(new DateTime(2026, 12, 24, 18, 30, 0));
    assertThat(ValueConverter.fromJson("2026-12-24T18:30:00", Date.class)).as("a date and time gives its date")
        .isEqualTo(new Date(2026, 12, 24));
    assertThat(ValueConverter.fromJson("2026-12-24", DateTime.class)).as("a date is at midnight")
        .isEqualTo(new DateTime(2026, 12, 24, 0, 0, 0));
    var utc = ZonedDateTime.of(2026, 12, 24, 17, 30, 0, 0, ZoneOffset.UTC);
    assertThat(ValueConverter.fromJson("2026-12-24T17:30:00Z", java.util.Date.class))
        .as("a result with an offset is the same moment").isEqualTo(java.util.Date.from(utc.toInstant()));
    assertThat(ValueConverter.fromJson("2026-12-24T17:30:00+00:00", LocalDateTime.class))
        .as("in the time zone of the engine").isEqualTo(utc.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime());
  }

  /** A structure fills a new object of the data class of the field, a list a List of the type of its elements. */
  @Test
  @SuppressWarnings("unchecked")
  void structuresAndListsOfADecision_becomeObjectsOfTheField() throws Exception {
    var recommendation = (Recommendation) ValueConverter.fromJson(
        Map.of("product", "Gold offer", "score", new BigDecimal("2.5"), "validUntil", "2027-01-31"), Recommendation.class);
    assertThat(recommendation.getProduct()).isEqualTo("Gold offer");
    assertThat(recommendation.getScore()).isEqualTo(2.5);
    assertThat(recommendation.getValidUntil()).isEqualTo(new Date(2027, 1, 31));

    Object labels = ValueConverter.fromJson(List.of("a", "b"), TestData.class.getMethod("getLabels").getGenericReturnType());
    assertThat(labels).as("the List of Ivy, as the field has it").isInstanceOf(ch.ivyteam.ivy.scripting.objects.List.class);
    assertThat((List<String>) labels).containsExactly("a", "b");
    Object positions = ValueConverter.fromJson(List.of(Map.of("city", "Bern", "country", "CH")),
        TestData.class.getMethod("getPositions").getGenericReturnType());
    assertThat((List<Address>) positions).singleElement().extracting(Address::getCity).isEqualTo("Bern");
    assertThat(ValueConverter.fromJson(null, Recommendation.class)).isNull();
  }

  @Test
  void resultThatDoesNotFitTheField_isRejectedWithReadableMessage() throws Exception {
    assertThatThrownBy(() -> ValueConverter.fromJson("a lot", Integer.class))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("a lot").hasMessageContaining("Integer");
    assertThatThrownBy(() -> ValueConverter.fromJson(new BigDecimal("3.5"), Integer.class)).as("no whole number")
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ValueConverter.fromJson(7, String.class)).as("a number is no text")
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cannot be converted to String");
    assertThatThrownBy(() -> ValueConverter.fromJson(List.of(1, 2), Integer.class)).as("a list is no number")
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ValueConverter.fromJson("soon", Date.class)).as("no ISO date")
        .hasMessageContaining("cannot be converted to Date");
    assertThatThrownBy(() -> ValueConverter.fromJson("18:30:00", Date.class)).as("a time has no date")
        .hasMessageContaining("cannot be converted to Date");
    assertThatThrownBy(() -> ValueConverter.fromJson("Zug", TestData.class.getMethod("getPositions").getGenericReturnType()))
        .as("a text is no list").hasMessageContaining("cannot be converted to");
    assertThatThrownBy(() -> ValueConverter.fromJson(Map.of("score", "high"), Recommendation.class))
        .hasMessage("The value 'high' (String) cannot be converted to Double in 'score'");
    assertThatThrownBy(() -> ValueConverter.fromJson(Map.of("rating", 5), Recommendation.class))
        .hasMessage("the data class Recommendation has no field 'rating' in 'rating'");
    for (Class<?> other : List.of(Duration.class, Segment.class, Object.class)) {
      assertThatThrownBy(() -> ValueConverter.fromJson(null, other)).as("a field of another type takes no result")
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("the field has the type " + other.getSimpleName())
          .hasMessageContaining("Supported are String, Boolean, Number");
    }
    assertThatThrownBy(() -> ValueConverter.fromJson(List.of(), java.util.List.class)).as("a list without a type of its elements")
        .hasMessageContaining("the field has the type List");
  }

  private static MappedType value(DmnType type) {
    return new MappedType.Value(type);
  }

  /** @param components name and type of each component */
  private static MappedType.Structure structure(String name, Object... components) {
    var structure = new MappedType.Structure(name);
    for (int index = 0; index < components.length; index += 2) {
      structure.addComponent((String) components[index], (MappedType) components[index + 1]);
    }
    return structure;
  }

  private static Map<String, Object> nullValued(String key) {
    var map = new HashMap<String, Object>();
    map.put(key, null);
    return map;
  }

  @Test
  void fieldsOfADataClass_areFoundTypedAndRead() {
    assertThat(BeanProperties.of(Customer.class)).as("in declaration order").extracting(BeanProperties.Property::name)
        .containsExactly("name", "segment", "age", "vip", "birthday", "lastContact", "tags", "address");

    // by name, for a Business Rule Task that maps nothing yet
    assertThat(FieldLocator.findByName(TestData.class, "in", "amount"))
        .get().extracting(FieldLocator.Field::expression).isEqualTo("in.amount");
    assertThat(FieldLocator.findByName(TestData.class, "in", "segment"))
        .get().extracting(FieldLocator.Field::expression).isEqualTo("in.customer.segment");
    assertThat(FieldLocator.findByName(TestData.class, "in", "city"))
        .as("a field of a nested data class, two levels down")
        .get().extracting(FieldLocator.Field::expression).isEqualTo("in.customer.address.city");
    assertThat(FieldLocator.findByName(TestData.class, "in", "Next Step"))
        .as("names of hand-written DMN models may differ in case and blanks")
        .get().extracting(FieldLocator.Field::expression).isEqualTo("in.nextStep");
    assertThat(FieldLocator.findByName(TestData.class, "in", "creditScore")).isEmpty();

    assertThat(FieldLocator.typeOf(TestData.class, "in.customer.age")).contains(Integer.class);
    assertThat(FieldLocator.typeOf(TestData.class, "in.customer.address.city")).as("two levels down")
        .contains(String.class);
    assertThat(FieldLocator.typeOf(TestData.class, "in.customer.unknown")).isEmpty();

    var data = new TestData();
    assertThat(FieldLocator.read(data, "in.customer.address.city")).contains(java.util.Optional.empty());
    assertThat(data.getCustomer()).as("reading must not change the process data").isNull();
    data.setAmount(5);
    assertThat(FieldLocator.read(data, "in.amount")).contains(java.util.Optional.of(5));
    assertThat(FieldLocator.read(data, "in.unknown")).as("not a field").isEmpty();
  }
}
