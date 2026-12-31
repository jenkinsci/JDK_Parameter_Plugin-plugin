package com.datalex.jdkparameter;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.EnvVars;
import hudson.model.AbstractBuild;
import hudson.model.FreeStyleBuild;
import hudson.model.FreeStyleProject;
import hudson.model.JDK;
import hudson.model.ParametersAction;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.StreamBuildListener;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.jvnet.hudson.test.CaptureEnvironmentBuilder;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.TestBuilder;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class JavaParameterValueTest {

    private static final JDK JDK_11 = new JDK("jdk-11", "/my/jdk/11");
    private static final JDK JDK_17 = new JDK("jdk-17", "/my/jdk/17");
    private static final JDK JDK_21 = new JDK("jdk-21", "/my/jdk/21");
    private static final JDK CURRENT = new JDK("current-jdk", System.getProperty("java.home"));

    private FreeStyleProject project;
    private JDK projectJDK;

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule rule) throws Exception {
        j = rule;
        j.jenkins.setJDKs(List.of(JDK_11, JDK_17, JDK_21, CURRENT));
        project = j.createFreeStyleProject();
        projectJDK = JDK_21;
        project.setJDK(projectJDK);
    }

    @Test
    void identityIncludesBothParameterNameAndJDK() {
        var selected = new JavaParameterValue("buildJdk", "", "jdk-11");
        assertNotEquals(selected, new JavaParameterValue("testJdk", "", "jdk-11"));
        assertNotEquals(selected, new JavaParameterValue("buildJdk", "", "jdk-17"));
    }

    @Test
    void queueKeepsDifferentJDKsSeparateButFoldsDuplicateRequests() throws Exception {
        var parameter = new JavaParameterDefinition(
                "buildJdk", "Build JDK", JDK_11.getName(), List.of(JavaParameterDefinition.ALL_JDK));
        project.addProperty(new ParametersDefinitionProperty(parameter));
        var queue = j.jenkins.getQueue();
        try {
            var first = queue.schedule2(project, 60, new ParametersAction(parameter.createValue("jdk-11")));
            var duplicate = queue.schedule2(project, 60, new ParametersAction(parameter.createValue("jdk-11")));
            assertTrue(first.isCreated());
            assertSame(first.getItem(), duplicate.getItem());
            assertTrue(queue.schedule2(project, 60, new ParametersAction(parameter.createValue("jdk-17")))
                    .isCreated());
            assertThat(queue.getItems(project).size(), is(2));
        } finally {
            queue.getItems(project).forEach(queue::cancel);
        }
    }

    private EnvVars buildWithDefault(String defaultJDK) throws Exception {
        project.addProperty(new ParametersDefinitionProperty(
                new JavaParameterDefinition("buildJdk", "", defaultJDK, List.of(JavaParameterDefinition.ALL_JDK))));
        var capture = new CaptureEnvironmentBuilder();
        project.getBuildersList().add(capture);
        j.buildAndAssertSuccess(project);
        return capture.getEnvVars();
    }

    @Test
    void systemDefaultDropsTheProjectJDKOnlyForThisBuild() throws Exception {
        var env = buildWithDefault(JavaParameterDefinition.DEFAULT_JDK);
        assertFalse(env.containsKey("JAVA_HOME"));
        assertFalse(env.containsKey("PATH+JDK"));
        assertThat(project.getJDK(), is(projectJDK));
    }

    @Test
    void systemDefaultPreservesAgentEnvironmentWhenProjectHasNoJDK() throws Exception {
        project.setJDK(new JDK(JavaParameterDefinition.DEFAULT_JDK, null));
        var value = new JavaParameterValue("buildJdk", "", JavaParameterDefinition.DEFAULT_JDK);
        var run = j.buildAndAssertSuccess(project);
        var env = new EnvVars("JAVA_HOME", "/agent/jdk");
        try (var listener = new StreamBuildListener(OutputStream.nullOutputStream(), StandardCharsets.UTF_8)) {
            value.createBuildWrapper(run).setUp(run, null, listener).buildEnvVars(env);
        }
        assertThat(env.get("JAVA_HOME"), is("/agent/jdk"));
    }

    @Test
    void unavailableJDKKeepsProjectEnvironmentAndWarns() throws Exception {
        assertThat(buildWithDefault("removed").get("JAVA_HOME"), is(projectJDK.getHome()));
        j.assertLogContains("The selected JDK is not available", project.getLastBuild());
    }

    @Test
    void savedSelectionMatchesLegacyCasing() throws Exception {
        assertThat(buildWithDefault("JDK-17").get("JAVA_HOME"), is(JDK_17.getHome()));
    }

    @Test
    void projectBasedWrapperRestoresBothNamedAndSystemJDKs() throws Exception {
        // A non-Build job uses the project JDK for the lifetime of the wrapper.
        var run = new AbstractBuild<FreeStyleProject, FreeStyleBuild>(project) {
            @Override
            public void run() {}
        };
        try (var listener = new StreamBuildListener(OutputStream.nullOutputStream(), StandardCharsets.UTF_8)) {
            var system = new JavaParameterValue("buildJdk", "", JavaParameterDefinition.DEFAULT_JDK);
            String originalConfig = project.getConfigFile().asString();
            var environment = system.createBuildWrapper(run).setUp(run, null, listener);
            assertNull(project.getJDK());
            project.save();
            assertThat(project.getConfigFile().asString(), is(originalConfig));
            environment.tearDown(run, listener);
            assertThat(project.getJDK(), is(projectJDK));
            assertThat(project.getConfigFile().asString(), is(originalConfig));

            project.setJDK(new JDK(JavaParameterDefinition.DEFAULT_JDK, null));
            var named = new JavaParameterValue("buildJdk", "", JDK_17.getName());
            environment = named.createBuildWrapper(run).setUp(run, null, listener);
            assertThat(project.getJDK(), is(JDK_17));
            environment.tearDown(run, listener);
            assertNull(project.getJDK());
        }
    }

    @Test
    void selectionAffectsOnlyTheRunningBuild() throws Exception {
        project.addProperty(new ParametersDefinitionProperty(new JavaParameterDefinition(
                "buildJdk", "Build JDK", JDK_17.getName(), List.of(JavaParameterDefinition.ALL_JDK))));
        project.getBuildersList().add(TestBuilder.of((run, launcher, listener) -> {
            assertThat(run.getEnvironment(listener).get("JAVA_HOME"), is(JDK_17.getHome()));
            assertThat(run.getProject().getJDK(), is(projectJDK));
        }));
        j.buildAndAssertSuccess(project);
        assertThat(project.getJDK(), is(projectJDK));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = " ")
    void missingSelectionKeepsProjectJDK(String selection) throws Exception {
        var value = new JavaParameterValue("buildJdk", "Build JDK", selection);
        assertNull(value.createBuildWrapper(j.buildAndAssertSuccess(project)));
        assertThat(project.getJDK(), is(projectJDK));
    }

    @Test
    void testGetSelectedJDK() {
        String selectedJDK = projectJDK.getName();
        JavaParameterValue value = new JavaParameterValue("JDK_NAME", "JDK description", selectedJDK);
        assertThat(value.getSelectedJDK(), is(selectedJDK));
    }

    @Test
    void testGetValue() {
        String selectedJDK = JDK_17.getName();
        JavaParameterValue value = new JavaParameterValue("JDK_NAME", "JDK 17 description", selectedJDK);
        assertThat(value.getValue(), is(selectedJDK));
    }

    @Test
    void testSetSelectedJDK() {
        String selectedJDK = JDK_17.getName();
        JavaParameterValue value = new JavaParameterValue("JDK_NAME", "JDK 17 description", selectedJDK);
        value.setSelectedJDK(selectedJDK);
        assertThat(value.getSelectedJDK(), is(selectedJDK));
    }

    @Test
    void testCreateBuildWrapper() throws Exception {
        var build = j.buildAndAssertSuccess(project);
        String selectedJDK = JDK_11.getName();
        JavaParameterValue value = new JavaParameterValue("JDK_NAME", "JDK 11 description", selectedJDK);
        JavaParameterBuildWrapper wrapper = (JavaParameterBuildWrapper) value.createBuildWrapper(build);
        assertTrue(wrapper.isJdkIsAvailable());
        assertThat(wrapper.getOriginalJDK(), is(projectJDK.getName()));
    }

    @Test
    void testCreateBuildWrapperWithDefaultJDK() throws Exception {
        var build = j.buildAndAssertSuccess(project);
        String selectedJDK = JavaParameterDefinition.DEFAULT_JDK;
        JavaParameterValue value = new JavaParameterValue("JDK_NAME", "Default JDK description", selectedJDK);
        JavaParameterBuildWrapper wrapper = (JavaParameterBuildWrapper) value.createBuildWrapper(build);
        assertThat(wrapper.getOriginalJDK(), is(projectJDK.getName()));
    }
}
