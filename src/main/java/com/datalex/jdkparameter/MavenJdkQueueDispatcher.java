package com.datalex.jdkparameter;

import hudson.Extension;
import hudson.model.AbstractProject;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Project;
import hudson.model.Queue;
import hudson.model.queue.CauseOfBlockage;
import hudson.model.queue.QueueTaskDispatcher;
import hudson.tasks.Maven;
import jenkins.model.Jenkins;

/** Maven module sets read the JDK from the project throughout a build. */
@Extension
public class MavenJdkQueueDispatcher extends QueueTaskDispatcher {
    @Override
    public CauseOfBlockage canRun(Queue.Item item) {
        // Project builds (including freestyle) apply the JDK to their own environment.
        if (!(item.task instanceof AbstractProject<?, ?> project)
                || !(project instanceof Maven.ProjectWithMaven)
                || project instanceof Project<?, ?>
                || !project.isConcurrentBuild()) {
            return null;
        }
        var parameters = project.getProperty(ParametersDefinitionProperty.class);
        if (parameters == null
                || parameters.getParameterDefinitions().stream().noneMatch(JavaParameterDefinition.class::isInstance)) {
            return null;
        }
        // An executor may already be assigned before the corresponding Run exists.
        if (project.isBuilding() || Jenkins.get().getQueue().isPending(project)) {
            return new CauseOfBlockage() {
                @Override
                public String getShortDescription() {
                    return "Waiting for the previous Maven build to restore the project's JDK";
                }
            };
        }
        return null;
    }
}
