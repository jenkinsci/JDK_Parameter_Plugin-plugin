package com.datalex.jdkparameter;

import static hudson.cli.CLICommandInvoker.Matcher.succeeded;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.cli.CLICommandInvoker;
import hudson.model.FreeStyleProject;
import hudson.model.JDK;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Result;
import hudson.model.StringParameterValue;
import hudson.tasks.BuildTrigger;
import java.util.List;
import net.sf.json.JSONObject;
import org.htmlunit.HttpMethod;
import org.htmlunit.WebRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.jvnet.hudson.test.CaptureEnvironmentBuilder;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;
import org.kohsuke.stapler.StaplerRequest2;

@WithJenkins
class JavaParameterDefinitionTest {

    private static final JDK JDK_11 = new JDK("jdk-11", "/my/jdk/11");
    private static final JDK JDK_17 = new JDK("jdk-17", "/my/jdk/17");
    private static final JDK JDK_21 = new JDK("jdk-21", "/my/jdk/21");
    private static final JDK CURRENT = new JDK("current-jdk", System.getProperty("java.home"));

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule rule) {
        j = rule;
        j.jenkins.setJDKs(List.of(JDK_11, JDK_17, JDK_21, CURRENT));
    }

    @Test
    void immutableChoicesCanBeSavedAndReloaded() throws Exception {
        var project = j.createFreeStyleProject();
        var definition = new JavaParameterDefinition("buildJdk", "Build JDK", JDK_11.getName(), List.of());
        project.addProperty(new ParametersDefinitionProperty(definition));
        j.configRoundtrip(project);
        var saved = (JavaParameterDefinition)
                project.getProperty(ParametersDefinitionProperty.class).getParameterDefinition("buildJdk");
        assertThat(saved.getDisplayableJDKs(), containsInAnyOrder(JDK_11.getName()));
        assertThat(saved.createValue("jdk-11").getSelectedJDK(), is("jdk-11"));
    }

    @Test
    void validationTracksInstalledToolsWithoutChangingAllowedChoices() {
        var definition = new JavaParameterDefinition("buildJdk", "", "jdk-11", List.of("jdk-17"));
        j.jenkins.setJDKs(List.of(JDK_17, JDK_21));
        assertThrows(IllegalArgumentException.class, () -> definition.createValue("jdk-11"));
        assertThrows(IllegalArgumentException.class, () -> definition.createValue("jdk-21"));
        assertThrows(IllegalArgumentException.class, () -> definition.createValue("(Default)"));
        assertThrows(IllegalArgumentException.class, () -> definition.createValue((String) null));
        j.jenkins.setJDKs(List.of(JDK_11, JDK_17));
        for (String choice : definition.getDisplayableJDKs()) {
            assertThat(definition.createValue(choice).getSelectedJDK(), is(choice));
        }
    }

    @Test
    void rebuildWithAllJDKsKeepsTheListDynamic() {
        var definition = new JavaParameterDefinition(
                "buildJdk", "Build JDK", JDK_11.getName(), List.of(JavaParameterDefinition.ALL_JDK));
        var copy = definition.copyWithDefaultValue(definition.createValue(JDK_17.getName()));
        j.jenkins.setJDKs(List.of(JDK_17, new JDK("jdk-25", "/my/jdk/25")));
        assertThat(copy.getDefaultJDK(), is(JDK_17.getName()));
        assertThat(copy.getDisplayableJDKs(), containsInAnyOrder("(Default)", "jdk-17", "jdk-25"));
    }

    @Test
    void rebuildIgnoresParametersWithAnotherTypeOrName() {
        var definition =
                new JavaParameterDefinition("buildJdk", "Build JDK", JDK_11.getName(), List.of(JDK_17.getName()));
        assertSame(definition, definition.copyWithDefaultValue(new StringParameterValue("buildJdk", "jdk-17")));
        assertSame(definition, definition.copyWithDefaultValue(new JavaParameterValue("other", "", "jdk-17")));
    }

    @Test
    void rebuildUsesPreviousSelectionWithoutChangingTheJobDefault() {
        var definition =
                new JavaParameterDefinition("buildJdk", "Build JDK", JDK_11.getName(), List.of(JDK_17.getName()));
        var previous = definition.createValue(JDK_17.getName());
        var copy = (JavaParameterDefinition) definition.copyWithDefaultValue(previous);
        assertThat(copy.getDefaultJDK(), is(JDK_17.getName()));
        assertThat(copy.getDisplayableJDKs(), containsInAnyOrder(JDK_11.getName(), JDK_17.getName()));
        assertThat(definition.getDefaultJDK(), is(JDK_11.getName()));
    }

    @Test
    void rebuildIgnoresAnUnavailableOrDisallowedSelection() {
        var definition =
                new JavaParameterDefinition("buildJdk", "Build JDK", JDK_11.getName(), List.of(JDK_17.getName()));
        var previous = definition.createValue(JDK_17.getName());
        j.jenkins.setJDKs(List.of(JDK_11, JDK_21));
        assertThat(definition.copyWithDefaultValue(previous), is(definition));
        var disallowed = new JavaParameterValue("buildJdk", "Build JDK", JDK_21.getName());
        assertThat(definition.copyWithDefaultValue(disallowed), is(definition));
    }

    @Test
    void cliBuildUsesNamedJDK() throws Exception {
        CaptureEnvironmentBuilder capture = new CaptureEnvironmentBuilder();
        FreeStyleProject project = createProject(capture);
        var result =
                new CLICommandInvoker(j, "build").invokeWithArgs(project.getFullName(), "-p", "buildJdk=jdk-17", "-s");
        assertThat(result, succeeded());
        assertThat(capture.getEnvVars().get("JAVA_HOME"), is(JDK_17.getHome()));
    }

    @ParameterizedTest
    @CsvSource({"?buildJdk=jdk-17, /my/jdk/17", "'', /my/jdk/11"})
    void remoteBuildUsesNamedOrDefaultJDK(String query, String expectedHome) throws Exception {
        CaptureEnvironmentBuilder capture = new CaptureEnvironmentBuilder();
        FreeStyleProject project = createProject(capture);
        try (var client = j.createWebClient()) {
            var url = j.getURL()
                    .toURI()
                    .resolve(project.getUrl() + "buildWithParameters" + query)
                    .toURL();
            client.getPage(client.addCrumb(new WebRequest(url, HttpMethod.POST)));
        }
        j.waitUntilNoActivity();
        j.assertBuildStatusSuccess(project.getLastBuild());
        assertThat(capture.getEnvVars().get("JAVA_HOME"), is(expectedHome));
    }

    @Test
    void removingTheOnlyAllowedJDKExplainsWhyTheBuildCannotStart() throws Exception {
        var job = j.createFreeStyleProject();
        job.addProperty(new ParametersDefinitionProperty(
                new JavaParameterDefinition("buildJdk", "", "jdk-17", List.of("jdk-17"))));
        try (var client = j.createWebClient()) {
            client.getOptions().setThrowExceptionOnFailingStatusCode(false);
            String url = job.getUrl() + "build?delay=0sec";
            var stale = client.goTo(url);
            j.jenkins.setJDKs(List.of(JDK_21));
            var staleResponse = j.submit(stale.getFormByName("parameters"));
            assertThat(staleResponse.getWebResponse().getStatusCode(), is(400));

            var page = client.goTo(url);
            assertTrue(page.asNormalizedText().contains("No selectable JDK is installed"));
            var response = j.submit(page.getFormByName("parameters"));
            assertThat(response.getWebResponse().getStatusCode(), is(400));
        }
        assertFalse(job.isInQueue());
        assertNull(job.getLastBuild());
    }

    @Test
    void formSelectionSupportsAllJDKsAndSystemDefault() {
        var parameter = new JavaParameterDefinition(
                "buildJdk", "Build JDK", JavaParameterDefinition.DEFAULT_JDK, List.of(JavaParameterDefinition.ALL_JDK));
        JSONObject form = new JSONObject();
        form.put("name", "buildJdk");
        form.put("selectedJDK", JDK_17.getName());
        var selected = (JavaParameterValue) parameter.createValue((StaplerRequest2) null, form);
        assertThat(selected.getName(), is("buildJdk"));
        assertThat(selected.getSelectedJDK(), is(JDK_17.getName()));
        assertThat(parameter.createValue("(Default)").getSelectedJDK(), is("(Default)"));
        assertThrows(IllegalArgumentException.class, () -> parameter.createValue("missing"));
    }

    @Test
    void removedJDKIsNotSelectable() {
        var parameter = new JavaParameterDefinition(
                "buildJdk", "Build JDK", JDK_11.getName(), List.of(JDK_17.getName(), JDK_21.getName()));
        j.jenkins.setJDKs(List.of(JDK_11, JDK_17));
        assertThat(parameter.getDisplayableJDKs(), containsInAnyOrder(JDK_11.getName(), JDK_17.getName()));
        assertThrows(IllegalArgumentException.class, () -> parameter.createValue(JDK_21.getName()));
    }

    @Test
    void namedSelectionRespectsAllowedJDKs() {
        var parameter = new JavaParameterDefinition("buildJdk", "Build JDK", null, List.of(JDK_17.getName()));
        assertThat(parameter.createValue(JDK_17.getName()).getSelectedJDK(), is(JDK_17.getName()));
        assertThrows(IllegalArgumentException.class, () -> parameter.createValue(JDK_21.getName()));
    }

    private FreeStyleProject createProject(CaptureEnvironmentBuilder capture) throws Exception {
        FreeStyleProject project = j.createFreeStyleProject();
        project.setQuietPeriod(0);
        project.setJDK(JDK_21);
        project.addProperty(new ParametersDefinitionProperty(
                new JavaParameterDefinition("buildJdk", "Build JDK", JDK_11.getName(), List.of(JDK_17.getName()))));
        project.getBuildersList().add(capture);
        return project;
    }

    @Test
    void downstreamBuildUsesDefaultJDK() throws Exception {
        FreeStyleProject upstream = j.createFreeStyleProject();
        FreeStyleProject downstream = j.createFreeStyleProject();
        downstream.setQuietPeriod(0);
        downstream.setJDK(JDK_21);
        downstream.addProperty(new ParametersDefinitionProperty(new JavaParameterDefinition(
                "buildJdk", "Build JDK", JDK_17.getName(), List.of(JavaParameterDefinition.ALL_JDK))));
        CaptureEnvironmentBuilder capture = new CaptureEnvironmentBuilder();
        downstream.getBuildersList().add(capture);
        upstream.getPublishersList().add(new BuildTrigger(downstream.getName(), Result.SUCCESS));
        j.jenkins.rebuildDependencyGraph();

        j.buildAndAssertSuccess(upstream);
        j.waitUntilNoActivity();

        j.assertBuildStatusSuccess(downstream.getLastBuild());
        assertThat(capture.getEnvVars().get("JAVA_HOME"), is(JDK_17.getHome()));
        assertThat(downstream.getJDK(), is(JDK_21));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = " ")
    void missingDefaultDoesNotOverrideProjectJDK(String defaultJdk) {
        JavaParameterDefinition param = new JavaParameterDefinition(
                "buildJdk", "Build JDK", defaultJdk, List.of(JavaParameterDefinition.ALL_JDK));
        assertNull(param.getDefaultParameterValue());
    }

    @Test
    void testGetJDKNames() {
        assertThat(
                JavaParameterDefinition.getJDKNames(),
                containsInAnyOrder(
                        JDK_11.getName(),
                        JDK_17.getName(),
                        JDK_21.getName(),
                        CURRENT.getName(),
                        JavaParameterDefinition.ALL_JDK,
                        JavaParameterDefinition.DEFAULT_JDK));
    }

    @Test
    void testGetJDKNamesDefault() {
        assertThat(
                JavaParameterDefinition.getJDKNamesDefault(),
                containsInAnyOrder(
                        JDK_11.getName(),
                        JDK_17.getName(),
                        JDK_21.getName(),
                        CURRENT.getName(),
                        JavaParameterDefinition.DEFAULT_JDK));
    }

    @Test
    void selectableJDKNamesOnlyIncludeInstalledTools() {
        var definition = new JavaParameterDefinition("buildJdk", "", JDK_11.getName(), List.of(JDK_17.getName()));
        assertThat(
                definition.getSelectableJDKNames(),
                containsInAnyOrder(JDK_11.getName(), JDK_17.getName(), JDK_21.getName(), CURRENT.getName()));
    }

    @Test
    void testGetAllowedJDKs() {
        List<String> allowedJDKs = List.of(JDK_11.getName());
        JavaParameterDefinition param =
                new JavaParameterDefinition(JDK_11.getName(), "JDK 11", CURRENT.getName(), allowedJDKs);
        assertThat(param.getAllowedJDKs(), containsInAnyOrder(JDK_11.getName()));
    }

    @Test
    void testGetAllowedJDKsWithAllJDKs() {
        List<String> allowedJDKs = List.of(JDK_17.getName(), JavaParameterDefinition.ALL_JDK);
        JavaParameterDefinition param =
                new JavaParameterDefinition(JDK_11.getName(), "JDK 11", CURRENT.getName(), allowedJDKs);
        assertThat(param.getAllowedJDKs(), hasItems(JavaParameterDefinition.ALL_JDK));
    }
}
