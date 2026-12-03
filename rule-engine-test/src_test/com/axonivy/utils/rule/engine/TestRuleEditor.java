package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.editor.RuleEditorController;
import com.axonivy.utils.rule.engine.editor.RuleEditorController.Notice;
import com.axonivy.utils.rule.engine.test.mock.MockDmnEngine;
import com.axonivy.utils.rule.engine.test.mock.TestStore;
import com.axonivy.utils.rule.engine.version.VersionStore;
import com.axonivy.utils.rule.engine.version.entity.ModelVersion;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;

import ch.ivyteam.ivy.bpm.exec.client.IvyProcessTest;
import ch.ivyteam.ivy.environment.Ivy;

/**
 * The dialog RuleEditor without its page: what it opens, what a check says, what a save stores. The page runs the
 * DMN editor of Apache KIE in the browser and hands the DMN over; here the test does. The DMN engine is replaced by
 * {@link MockDmnEngine}.
 */
@IvyProcessTest(enableWebServer = true)
class TestRuleEditor {

  private static final String DMN = "<definitions xmlns=\"https://www.omg.org/spec/DMN/20230324/MODEL/\" name=\"discount\"/>";

  @BeforeEach
  void setup() {
    MockDmnEngine.reset();
    TestStore.clear();
  }

  @Test
  void opensTheActiveVersion_orAnOlderOne() {
    TestStore.store("discount", DMN, VersionSource.API, null);
    TestStore.store("discount", TestStore.dmn("discount", "discount", "segment"), VersionSource.PORTAL, true);

    var active = RuleEditorController.open("discount", null);
    var older = RuleEditorController.open("discount", 1);

    assertThat(active.isOpened()).isTrue();
    assertThat(active.getVersion()).isEqualTo(2);
    assertThat(active.getState()).isEqualTo("Version 2 · Active");
    assertThat(active.getNotices()).isEmpty();
    assertThat(older.getDmn()).isEqualTo(DMN);
    assertThat(older.getState()).isEqualTo("Version 1 · Retired");
  }

  @Test
  void aModelThatIsNotStoredIsReadFromItsProject() {
    var editor = RuleEditorController.open("invoice-discount", null);

    assertThat(editor.getVersion()).isNull();
    assertThat(editor.getState()).startsWith("File of project rule-engine-demo").endsWith("not stored yet");
    assertThat(editor.getDmn()).contains("<definitions").contains("Silver customer");
  }

  @Test
  void anUnknownModel_orNone_isNotOpened() {
    var unknown = RuleEditorController.open("no-such-rule", null);
    var none = RuleEditorController.open(null, null);

    assertThat(unknown.isOpened()).isFalse();
    assertThat(unknown.getNotices()).extracting(Notice::severity).containsExactly("error");
    assertThat(unknown.getNotices().get(0).text()).contains("no-such-rule");
    assertThat(none.isOpened()).isFalse();
    assertThat(none.getNotices()).containsExactly(new Notice("error", "Which rule? Start the editor with the name of a model."));
  }

  @Test
  void check_saysWhatTheDmnEngineFound() {
    TestStore.store("discount", DMN, VersionSource.API, null);
    var editor = RuleEditorController.open("discount", null);

    editor.check();
    assertThat(editor.getNotices()).containsExactly(new Notice("info", "The model discount is valid."));

    MockDmnEngine.onValidate(call -> """
        [{"severity":"ERROR","message":"Missing output","sourceId":"_rule3"}]""");
    editor.setDmn(DMN.replace("discount", "discount2"));
    editor.check();
    assertThat(editor.getNotices()).containsExactly(
        new Notice("error", "The model discount has errors:"),
        new Notice("warn", "ERROR: Missing output (_rule3)"));
    assertThat(MockDmnEngine.calls("validate").get(1).dmn()).as("what the editor holds").contains("discount2");
    assertThat(editor.isSaved()).isFalse();
    assertThat(VersionStore.current().versions("discount")).as("a check stores nothing").hasSize(1);
  }

  @Test
  void save_storesAVersionOfTheRuleOwner_liveOrAsDraft() {
    var editor = RuleEditorController.open("invoice-discount", null);
    editor.setDescription("Gold 20");

    editor.save(true);

    assertThat(editor.isSaved()).isTrue();
    assertThat(editor.getState()).isEqualTo("Version 1 · Active");
    assertThat(editor.getNotices()).containsExactly(new Notice("info", "Version 1 of invoice-discount is saved and active."));
    assertThat(editor.getDescription()).as("ready for the next change").isNull();
    ModelVersion stored = VersionStore.current().versions("invoice-discount").get(0);
    assertThat(stored.source()).isEqualTo(VersionSource.PORTAL);
    assertThat(stored.description()).isEqualTo("Gold 20");
    assertThat(stored.author()).isEqualTo(Ivy.session().getSessionUserName());
    assertThat(MockDmnEngine.calls("validate")).as("the DMN engine checks it first").hasSize(1);

    editor.save(true);
    assertThat(editor.getNotices()).containsExactly(
        new Notice("info", "The model equals version 1 of invoice-discount, no new version was created."));

    editor.setDmn(TestStore.dmn("invoice-discount", "discount", "segment"));
    editor.setDescription(" ");
    editor.save(false);
    assertThat(editor.getState()).isEqualTo("Version 2 · Draft");
    assertThat(editor.getNotices()).containsExactly(new Notice("info", "Version 2 of invoice-discount is saved as draft."));
    assertThat(VersionStore.current().versions("invoice-discount").get(0).description()).isNull();
  }

  @Test
  void aModelWithErrors_isRefusedWithTheFindings() {
    MockDmnEngine.onValidate(call -> MockDmnEngine.findings("Rule 3: the input entry 'Goldd' is not an allowed value"));
    var editor = RuleEditorController.open("invoice-discount", null);

    editor.save(true);

    assertThat(editor.isSaved()).isFalse();
    assertThat(editor.getNotices()).extracting(Notice::severity).containsExactly("error", "warn");
    assertThat(editor.getNotices().get(1).text()).isEqualTo("ERROR: Rule 3: the input entry 'Goldd' is not an allowed value");
    assertThat(VersionStore.current().exists("invoice-discount")).as("nothing is stored").isFalse();
  }
}
