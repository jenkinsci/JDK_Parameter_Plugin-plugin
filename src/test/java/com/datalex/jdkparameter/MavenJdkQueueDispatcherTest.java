package com.datalex.jdkparameter;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import hudson.BulkChange;
import hudson.model.AbstractBuild;
import hudson.model.AbstractProject;
import hudson.model.Descriptor;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Queue;
import hudson.tasks.Maven;
import hudson.tasks.Publisher;
import hudson.util.DescribableList;
import java.util.Calendar;
import java.util.List;
import jenkins.model.Jenkins;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class MavenJdkQueueDispatcherTest {
    @Test
    void onlyBlocksOverlappingMavenJobsWithAJdkParameter(JenkinsRule j) throws Exception {
        var dispatcher = new MavenJdkQueueDispatcher();
        var job = new MavenJob(j.jenkins);
        var item = new Queue.WaitingItem(Calendar.getInstance(), job, List.of());
        try (var change = new BulkChange(job)) {
            job.setConcurrentBuild(true);
            job.running = true;
            assertNull(dispatcher.canRun(item));
            job.addProperty(parameters());
        }
        assertNotNull(dispatcher.canRun(item));
        job.running = false;
        assertNull(dispatcher.canRun(item));

        var freestyle = j.createFreeStyleProject();
        freestyle.setConcurrentBuild(true);
        freestyle.addProperty(parameters());
        assertNull(dispatcher.canRun(new Queue.WaitingItem(Calendar.getInstance(), freestyle, List.of())));
    }

    private static ParametersDefinitionProperty parameters() {
        return new ParametersDefinitionProperty(
                new JavaParameterDefinition("buildJdk", "", "jdk-17", List.of("jdk-17")));
    }

    // Model Maven's project-level JDK without adding the Maven plugin as a dependency.
    private static class MavenJob extends AbstractProject<MavenJob, MavenRun> implements Maven.ProjectWithMaven {
        boolean running;

        MavenJob(Jenkins parent) {
            super(parent, "maven");
        }

        @Override
        public boolean isBuilding() {
            return running;
        }

        @Override
        protected Class<MavenRun> getBuildClass() {
            return MavenRun.class;
        }

        @Override
        public DescribableList<Publisher, Descriptor<Publisher>> getPublishersList() {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isFingerprintConfigured() {
            return false;
        }

        @Override
        public Maven.MavenInstallation inferMavenInstallation() {
            throw new UnsupportedOperationException();
        }
    }

    private abstract static class MavenRun extends AbstractBuild<MavenJob, MavenRun> {
        MavenRun(MavenJob job) {
            super(job, Calendar.getInstance());
        }
    }
}
