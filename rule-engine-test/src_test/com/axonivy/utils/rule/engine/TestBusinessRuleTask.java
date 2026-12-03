package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.RuleEngineConfig.Var;
import com.axonivy.utils.rule.engine.program.internal.RuleErrors;
import com.axonivy.utils.rule.engine.program.internal.RuleTaskExecutor;
import com.axonivy.utils.rule.engine.test.Address;
import com.axonivy.utils.rule.engine.test.Customer;
import com.axonivy.utils.rule.engine.test.Segment;
import com.axonivy.utils.rule.engine.test.TestData;
import com.axonivy.utils.rule.engine.test.mock.MockDmnEngine;
import com.axonivy.utils.rule.engine.test.mock.TestStore;
import com.axonivy.utils.rule.engine.version.VersionStore;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;
import com.axonivy.utils.rule.engine.version.entity.VersionStatus;

import ch.ivyteam.ivy.bpm.engine.client.BpmClient;
import ch.ivyteam.ivy.bpm.engine.client.ExecutionResult;
import ch.ivyteam.ivy.bpm.engine.client.element.BpmProcess;
import ch.ivyteam.ivy.bpm.exec.client.IvyProcessTest;
import ch.ivyteam.ivy.environment.AppFixture;
import ch.ivyteam.ivy.scripting.objects.Date;
import ch.ivyteam.ivy.scripting.objects.DateTime;
import ch.ivyteam.ivy.scripting.objects.Time;

import tools.jackson.databind.JsonNode;

/** The Business Rule Task in a process, with {@link MockDmnEngine}. */
@IvyProcessTest(enableWebServer = true)
class TestBusinessRuleTask {

  private static final BpmProcess RULE_TEST = BpmProcess.name("RuleTest");

  @BeforeEach
  public void setup(AppFixture fixture) {
    MockDmnEngine.reset();
    TestStore.clear();
    fixture.var(Var.TIMEOUT_SECONDS, "10");
  }

  @Test
  void inputsAndResults_goToTheMappedFields(BpmClient client) {
    TestStore.store("mock-discount", "discount:number", "amount:number", "name", "city", "vip:boolean");
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"discount\":12.5}"));

    var execution = execute(client, "mockDiscount", sampleData());
    TestData result = execution.subResult().param("data", TestData.class);

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getDiscount()).as("result 'discount' is written to in.discount").isEqualTo(12.5);
    assertThat(decidedBy(execution, "mock-discount")).as("the model version is stored on the case").isEqualTo(1);

    var call = MockDmnEngine.calls("evaluate").get(0);
    assertThat(call.dmn()).as("the file of the active version")
        .isEqualTo(VersionStore.current().content("mock-discount", 1));
    JsonNode input = call.input();
    assertThat(input.get("amount").asInt()).as("in.amount").isEqualTo(1500);
    assertThat(input.get("name").asString()).as("in.customer.name").isEqualTo("Jane Doe");
    assertThat(input.get("city").asString()).as("in.customer.address.city").isEqualTo("Zug");
    assertThat(input.get("vip").asBoolean()).as("in.customer.vip").isTrue();
  }

  @Test
  void fieldsThatAreNotSet_areSentAsNull(BpmClient client) {
    TestStore.store("mock-discount", "discount:number", "amount:number", "name", "city");
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"discount\":null}"));
    var data = new TestData();
    data.setDiscount(99);

    TestData result = run(client, "mockDiscount", data);

    assertThat(result.getErrorMessage()).isNull();
    JsonNode input = MockDmnEngine.calls("evaluate").get(0).input();
    assertThat(input.propertyNames()).containsExactlyInAnyOrder("amount", "name", "city");
    assertThat(input.get("amount").isNull()).isTrue();
    assertThat(input.get("name").isNull()).isTrue();
    assertThat(result.getDiscount()).as("a null result clears the field").isNull();
  }

  @Test
  void mappedInputsAndResult_useTheChosenProcessData(BpmClient client) {
    // the element maps amount to in.purchaseAmount, name to a calculation and score to in.points
    TestStore.store("mock-explicit", "score:number", "amount:number", "name");
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"score\":42}"));
    var data = sampleData();
    data.setPurchaseAmount(2500);

    TestData result = run(client, "mapped", data);

    assertThat(result.getErrorMessage()).isNull();
    JsonNode input = MockDmnEngine.calls("evaluate").get(0).input();
    assertThat(input.get("amount").asInt()).as("chosen: in.purchaseAmount, not in.amount").isEqualTo(2500);
    assertThat(input.get("name").asString()).as("chosen: a calculation").isEqualTo("Jane Doe (GOLD)");
    assertThat(result.getPoints()).as("the result 'score' fills the chosen in.points").isEqualTo(42);
  }

  @Test
  void wholeModel_everyResultGoesToItsField(BpmClient client) {
    TestStore.store("mock-all", "any", "amount:number");
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results(
        "{\"approved\":true,\"nextStep\":\"Route to CFO\",\"points\":3,\"discount\":10,\"type\":\"Gold\"}"));

    TestData result = run(client, "wholeModel", sampleData());

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getApproved()).as("truth value").isTrue();
    assertThat(result.getNextStep()).as("text").isEqualTo("Route to CFO");
    assertThat(result.getPoints()).as("number as Integer").isEqualTo(3);
    assertThat(result.getDiscount().intValue()).as("number").isEqualTo(10);
    assertThat(result.getType()).as("no field chosen: not written, though in.type has its name").isEqualTo("Silver");
  }

  /** The whole decision is no row of the mask, so a column with its name is just a column. */
  @Test
  void columnNamedLikeItsDecision_fillsItsOwnField(BpmClient client) {
    TestStore.store("mock-columns", TestStore.dmn("mock-columns", "discount", List.of("discount:number", "reason"), "amount:number"),
        VersionSource.API, null);
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"discount\":{\"discount\":5,\"reason\":\"Gold customer\"}}"));

    TestData result = run(client, "columns", sampleData());

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getDiscount().intValue()).as("the column discount").isEqualTo(5);
    assertThat(result.getNextStep()).as("the column reason").isEqualTo("Gold customer");
  }

  /** Here a duration, also inside a structure. */
  @Test
  void decisionWithATypeThatIsNotSupported_isNotEvaluated(BpmClient client) {
    TestStore.store("mock-discount", "discount:number", "amount:days and time duration");
    String component = TestStore.withTypes(TestStore.dmn("mock-collect", "offices", "amount:tTerms"),
        TestStore.structure("tTerms", "period:days and time duration"));
    TestStore.store("mock-collect", component, VersionSource.API, null);

    assertThat(mappingError(client, "mockDiscount"))
        .contains("The decision 'discount' in model 'mock-discount' uses types that are not supported")
        .contains("the input 'amount' has the type days and time duration")
        .contains("Supported are string, number, boolean, date, time, date and time, structures and lists");
    assertThat(mappingError(client, "collected")).contains("the input 'amount' has the type days and time duration in 'period'");
    assertThat(MockDmnEngine.calls("evaluate")).isEmpty();
  }

  /** Also a component of a structure, or a component the data class lacks; nothing is sent. */
  @Test
  void inputThatDoesNotFitItsProcessData_raisesMappingError(BpmClient client) {
    TestStore.store("mock-discount", "discount:number", "amount:string");
    assertThat(mappingError(client, "mockDiscount")).contains("The input 'amount'")
        .contains("has the type string, but in.amount gives a value of the type Integer");

    storeCustomer(TestStore.structure("tCustomer", "name:number"));
    assertThat(mappingError(client, "types")).contains("The component 'name' of the input 'customer'")
        .contains("has the type number, but in.customer.name gives a value of the type String");

    storeCustomer(TestStore.structure("tCustomer", "name", "nickname"));
    assertThat(mappingError(client, "types")).contains("Cannot map in.customer to the input 'customer'")
        .contains("the data class Customer has no field 'nickname'");
    assertThat(MockDmnEngine.calls("evaluate")).isEmpty();
  }

  @Test
  void resultsOfEveryType_fillTheirFields(BpmClient client) {
    String dmn = TestStore.withTypes(TestStore.dmn("mock-results", "results", List.of("dueDate:date",
        "deliveredAt:date and time", "openingTime:time", "labels:tLabels", "recommendation:tRecommendation",
        "positions:tAddresses"), "amount:number"),
        TestStore.listOf("tLabels", "string") + TestStore.structure("tRecommendation", "product", "score:number", "validUntil:date")
            + TestStore.structure("tAddress", "city", "country") + TestStore.listOf("tAddresses", "tAddress"));
    TestStore.store("mock-results", dmn, VersionSource.API, null);
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("""
        {"results": {"dueDate": "2027-01-31", "deliveredAt": "2027-01-15T16:45:00", "openingTime": "07:30:00",
          "labels": ["express", "fragile"], "recommendation": {"product": "Lamp", "score": 0.5, "validUntil": "2027-02-28"},
          "positions": [{"city": "Basel", "country": "CH"}]}}"""));

    TestData result = run(client, "typedResults", sampleData());

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getDueDate()).isEqualTo(new Date(2027, 1, 31));
    assertThat(result.getDeliveredAt()).isEqualTo(new DateTime(2027, 1, 15, 16, 45, 0));
    assertThat(result.getOpeningTime()).isEqualTo(new Time(7, 30, 0));
    assertThat(result.getLabels()).containsExactly("express", "fragile");
    assertThat(result.getRecommendation().getProduct()).isEqualTo("Lamp");
    assertThat(result.getRecommendation().getValidUntil()).isEqualTo(new Date(2027, 2, 28));
    assertThat(result.getPositions()).singleElement().extracting(Address::getCity).isEqualTo("Basel");
  }

  /** Hit policy COLLECT. */
  @Test
  void rowsOfEveryMatchingRule_fillAListOfDataClasses(BpmClient client) {
    String table = TestStore.dmn("mock-collect", "offices", List.of("city", "country"), "amount:number");
    TestStore.store("mock-collect", TestStore.withHitPolicy(table, "COLLECT"), VersionSource.API, null);
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results(
        "{\"offices\":[{\"city\":\"Zug\",\"country\":\"CH\"},{\"city\":\"Vienna\",\"country\":\"AT\"}]}"));

    TestData result = run(client, "collected", sampleData());

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getPositions()).extracting(Address::getCity).containsExactly("Zug", "Vienna");
  }

  @Test
  void resultThatIsNotOneRow_raisesMappingError(BpmClient client) {
    TestStore.store("mock-columns", TestStore.dmn("mock-columns", "discount", List.of("discount:number", "reason"), "amount:number"),
        VersionSource.API, null);
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results(
        "{\"discount\":[{\"discount\":5,\"reason\":\"a\"},{\"discount\":7,\"reason\":\"b\"}]}"));
    TestData data = sampleData();
    data.setDiscount(99);

    TestData result = run(client, "columns", data);

    assertThat(result.getErrorCode()).isEqualTo(RuleErrors.MAPPING);
    assertThat(result.getErrorMessage()).contains("The decision 'discount' has the output columns [discount, reason]")
        .contains("not one row");
    assertThat(result.getDiscount().intValue()).as("the field keeps its value").isEqualTo(99);
  }

  /** Elements saved before the mask had a mapping. */
  @Test
  void elementWithoutAnyMapping_findsTheFieldsByName(BpmClient client) {
    TestStore.store("mock-legacy", "discount:number", "amount:number", "vip:boolean", "city");
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"discount\":12.5}"));

    TestData result = run(client, "legacy", sampleData());

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getDiscount()).as("the result discount in in.discount").isEqualTo(12.5);
    JsonNode input = MockDmnEngine.calls("evaluate").get(0).input();
    assertThat(input.get("city").asString()).as("in.customer.address.city").isEqualTo("Zug");
  }

  /** The file New DMN Rule writes from TestData and Recommendation. */
  @Test
  void dataClass_isSentAsTheStructureOfItsInput(BpmClient client) {
    TestStore.store("generated-rule", TestStore.generatedRule(), VersionSource.API, null);
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results(
        "{\"generated_rule\":{\"product\":\"Gold offer\",\"score\":2.5,\"validUntil\":\"2027-01-31\"}}"));

    TestData result = run(client, "generatedRule", typedData());

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getRecommendation().getProduct()).isEqualTo("Gold offer");
    assertThat(result.getRecommendation().getScore()).isEqualTo(2.5);
    assertThat(result.getRecommendation().getValidUntil()).isEqualTo(new Date(2027, 1, 31));

    JsonNode testData = MockDmnEngine.calls("evaluate").get(0).input().get("testData");
    assertThat(testData.get("amount").asInt()).isEqualTo(1500);
    assertThat(testData.get("orderDate").asString()).isEqualTo("2026-12-15");
    assertThat(testData.get("orderedAt").asString()).isEqualTo("2026-12-15T09:30:00");
    assertThat(testData.get("openingTime").asString()).isEqualTo("08:00:00");
    assertThat(testData.get("positions").get(1).get("country").asString()).isEqualTo("CH");
    assertThat(testData.get("labels").get(0).asString()).isEqualTo("new");
    assertThat(testData.get("recommendation").isNull()).as("a data class that is not set").isTrue();
    assertThat(testData.has("deliveryTime")).as("a Duration is no component: New DMN Rule leaves it out").isFalse();
    JsonNode customer = testData.get("customer");
    assertThat(customer.get("birthday").asString()).isEqualTo("1985-03-07");
    assertThat(customer.get("lastContact").asString()).isEqualTo("2026-11-14T08:15:30");
    assertThat(customer.get("tags").get(1).asString()).isEqualTo("newsletter");
    assertThat(customer.get("address").get("city").asString()).isEqualTo("Zug");
    assertThat(customer.has("segment")).as("nor an enum").isFalse();
  }

  @Test
  void dmnError_raisesBpmnError(BpmClient client) {
    TestStore.store("mock-discount", "discount:number", "amount:number");
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.failed("discount", "the value is not allowed"));

    TestData result = run(client, "mockDiscount", sampleData());

    assertThat(result.getErrorCode()).isEqualTo(RuleErrors.DMN);
    assertThat(result.getErrorMessage()).contains("the value is not allowed");
    assertThat(result.getDiscount()).isNull();
  }

  @Test
  void unknownModel_raisesBpmnError(BpmClient client) {
    TestData result = run(client, "mockDiscount", sampleData());

    assertThat(result.getErrorCode()).isEqualTo(RuleErrors.DMN);
    assertThat(result.getErrorMessage()).contains("mock-discount");
    assertThat(MockDmnEngine.calls()).as("nothing to evaluate").isEmpty();
  }

  @Test
  void timeout_raisesBpmnError(BpmClient client, AppFixture fixture) {
    fixture.var(Var.TIMEOUT_SECONDS, "1");
    TestStore.store("mock-slow", "slow:number");
    MockDmnEngine.onEvaluate(call -> {
      sleep(4000);
      return MockDmnEngine.results("{\"slow\":1}");
    });

    long start = System.currentTimeMillis();
    TestData result = run(client, "timeout", sampleData());
    long duration = System.currentTimeMillis() - start;

    assertThat(result.getErrorCode()).isEqualTo(RuleErrors.TIMEOUT);
    assertThat(duration).as("RuleEngine.TimeoutSeconds is 1 second").isLessThan(3500);
  }

  @Test
  void incompleteConfiguration_raisesMappingError(BpmClient client) {
    TestStore.store("mock-discount", "discount:number", "amount:number", "type");

    assertThat(mappingError(client, "unconfigured")).contains("No decision selected");
    assertThat(mappingError(client, "mockDiscount")).as("in.type is not taken by its name").contains("[type]")
        .contains("Choose the process data of each input in the section Input of the Business Rule Task");
    assertThat(MockDmnEngine.calls("evaluate")).isEmpty();
  }

  @Test
  void resultThatDoesNotFitTheField_raisesMappingError(BpmClient client) {
    TestStore.store("mock-discount", "discount:number", "amount:number");
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"discount\":\"a lot\"}"));

    assertThat(mappingError(client, "mockDiscount")).contains("in.discount").contains("a lot");
  }

  @Test
  void dmnFileOfTheProject_isStoredAsVersion_once(BpmClient client) {
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"discount\":15}"));
    var data = sampleData();
    data.setType("Gold");

    TestData first = run(client, "demoDiscount", data);
    TestData second = run(client, "demoDiscount", data);

    assertThat(first.getErrorMessage()).isNull();
    assertThat(first.getDiscount().intValue()).isEqualTo(15);
    assertThat(second.getDiscount().intValue()).isEqualTo(15);
    var versions = VersionStore.current().versions("discount");
    assertThat(versions).as("unchanged content is stored once").hasSize(1);
    assertThat(versions.get(0).source()).isEqualTo(VersionSource.PROJECT);
    assertThat(versions.get(0).author()).as("the application and its version").matches(".+ v\\d+");
    assertThat(versions.get(0).description()).startsWith("Deployed with project rule-engine-test");
    assertThat(versions.get(0).status()).as("the first version goes live").isEqualTo(VersionStatus.ACTIVE);
    assertThat(MockDmnEngine.calls("validate")).as("the DMN engine checks the file before it is stored").hasSize(1);
    var evaluations = MockDmnEngine.calls("evaluate");
    assertThat(evaluations).as("every evaluation sends the file").hasSize(2);
    assertThat(evaluations.get(0).dmn()).isEqualTo(VersionStore.current().content("discount", 1));
    JsonNode input = evaluations.get(0).input();
    assertThat(input.propertyNames()).as("the inputs of dmn/discount.dmn")
        .containsExactlyInAnyOrder("purchaseAmount", "type", "country");
    assertThat(input.get("type").asString()).isEqualTo("Gold");
  }

  @Test
  void dmnFileWithErrors_isNotStored(BpmClient client) {
    MockDmnEngine.onValidate(call -> MockDmnEngine.findings("no such column"));

    TestData result = run(client, "demoDiscount", sampleData());

    assertThat(result.getErrorCode()).isEqualTo(RuleErrors.DMN);
    assertThat(result.getErrorMessage()).contains("no such column");
    assertThat(VersionStore.current().exists("discount")).isFalse();
  }

  /** A rule owner's column, unknown to the file but mapped already. */
  @Test
  void versionFromThePortal_answers_withTheInputsItNeeds(BpmClient client) {
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"discount\":20}"));
    run(client, "demoDiscount", sampleData()); // stores the file as version 1
    TestStore.store("discount", TestStore.dmn("discount", "discount:number", "purchaseAmount:number", "type", "country", "city"),
        VersionSource.PORTAL, true);

    var execution = execute(client, "demoDiscount", sampleData());
    TestData result = execution.subResult().param("data", TestData.class);

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getDiscount().intValue()).isEqualTo(20);
    assertThat(decidedBy(execution, "discount")).isEqualTo(2);
    var evaluation = MockDmnEngine.calls("evaluate").get(1);
    assertThat(evaluation.dmn()).isEqualTo(VersionStore.current().content("discount", 2));
    assertThat(evaluation.input().propertyNames()).as("the inputs of the version from the Portal")
        .containsExactlyInAnyOrder("purchaseAmount", "type", "country", "city");
    assertThat(evaluation.input().get("city").asString()).as("mapped to in.customer.address.city").isEqualTo("Zug");
    assertThat(VersionStore.current().versions("discount")).as("the unchanged file is not stored again").hasSize(2);
  }

  private static String mappingError(BpmClient client, String signature) {
    TestData result = run(client, signature, sampleData());
    assertThat(result.getErrorCode()).isEqualTo(RuleErrors.MAPPING);
    return result.getErrorMessage();
  }

  private static void storeCustomer(String structure) {
    TestStore.store("mock-types", TestStore.withTypes(TestStore.dmn("mock-types", "check:boolean", "customer:tCustomer"),
        structure), VersionSource.API, true);
  }

  static TestData run(BpmClient client, String signature, TestData data) {
    return execute(client, signature, data).subResult().param("data", TestData.class);
  }

  static ExecutionResult execute(BpmClient client, String signature, TestData data) {
    return client.start()
        .subProcess(RULE_TEST.elementName(signature + "(TestData)"))
        .withParam("data", data)
        .execute();
  }

  static Integer decidedBy(ExecutionResult execution, String model) {
    String version = execution.workflow().activeCase().customFields()
        .stringField(RuleTaskExecutor.VERSION_FIELD_PREFIX + model).getOrNull();
    return version == null ? null : Integer.valueOf(version);
  }

  static TestData sampleData() {
    var address = new Address();
    address.setCity("Zug");
    address.setCountry("CH");
    var customer = new Customer();
    customer.setName("Jane Doe");
    customer.setSegment(Segment.GOLD);
    customer.setAge(41);
    customer.setVip(true);
    customer.setBirthday(new Date(1985, 3, 7));
    customer.setLastContact(new DateTime(2026, 11, 14, 8, 15, 30));
    customer.setTags(ch.ivyteam.ivy.scripting.objects.List.create(String.class, List.of("vip", "newsletter")));
    customer.setAddress(address);
    var data = new TestData();
    data.setCustomer(customer);
    data.setAmount(1500);
    data.setPurchaseAmount(1500);
    data.setType("Silver");
    return data;
  }

  static TestData typedData() {
    var data = sampleData();
    data.setOrderDate(new Date(2026, 12, 15));
    data.setOrderedAt(new DateTime(2026, 12, 15, 9, 30, 0));
    data.setOpeningTime(new Time(8, 0, 0));
    data.setLabels(ch.ivyteam.ivy.scripting.objects.List.create(String.class, List.of("new")));
    data.setPositions(ch.ivyteam.ivy.scripting.objects.List.create(Address.class, List.of(address("Zug"), address("Bern"))));
    return data;
  }

  private static Address address(String city) {
    var address = new Address();
    address.setCity(city);
    address.setCountry("CH");
    return address;
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
    }
  }
}
