package com.datalex.jdkparameter;

import hudson.BulkChange;
import hudson.Launcher;
import hudson.model.AbstractBuild;
import hudson.model.Build;
import hudson.model.BuildListener;
import hudson.model.JDK;
import hudson.model.Node;
import hudson.tasks.BuildWrapper;
import java.io.IOException;
import java.util.Map;

/**
 * Created with IntelliJ IDEA.
 * User: barisbatiege
 * Date: 6/28/13
 * Time: 11:20 AM
 * To change this template use File | Settings | File Templates.
 */
public class JavaParameterBuildWrapper extends BuildWrapper {

    private String originalJDK;
    private boolean jdkIsAvailable;
    private JDK selectedJDK;

    void setSelectedJDK(JDK selectedJDK) {
        this.selectedJDK = selectedJDK;
    }

    public String getOriginalJDK() {
        return originalJDK;
    }

    public void setOriginalJDK(String originalJDK) {
        this.originalJDK = originalJDK;
    }

    public boolean isJdkIsAvailable() {
        return jdkIsAvailable;
    }

    public void setJdkIsAvailable(boolean jdkIsAvailable) {
        this.jdkIsAvailable = jdkIsAvailable;
    }

    @Override
    public Environment setUp(AbstractBuild build, Launcher launcher, BuildListener listener)
            throws IOException, InterruptedException {
        if (!jdkIsAvailable) {
            listener.getLogger().println("[JDK Parameter]: The selected JDK is not available.");
            return new Environment() {};
        }
        if (build instanceof Build<?, ?>) {
            // Freestyle jobs can run concurrently, and matrix configurations cannot be modified.
            Node node = build.getBuiltOn();
            JDK jdk = selectedJDK != null && node != null ? selectedJDK.forNode(node, listener) : selectedJDK;
            boolean hasProjectJDK = build.getProject().getJDK() != null;
            return new Environment() {
                @Override
                public void buildEnvVars(Map<String, String> env) {
                    if (jdk != null) {
                        jdk.buildEnvVars(env);
                    } else if (hasProjectJDK) {
                        // The system default must not inherit a JDK configured on the job.
                        env.remove("JAVA_HOME");
                        env.remove("PATH+JDK");
                    }
                }
            };
        }

        // Maven module sets launch their agent using the project's JDK directly.
        var project = build.getProject();
        JDK original = project.getJDK();
        JDK systemDefault = new JDK(JavaParameterDefinition.DEFAULT_JDK, null);
        // Maven also saves the project when it discovers the root module. Defer those
        // saves until teardown so they include the module but not the build's JDK.
        BulkChange change = new BulkChange(project);
        try {
            project.setJDK(selectedJDK == null ? systemDefault : selectedJDK);
        } catch (IOException | RuntimeException | Error e) {
            change.abort();
            throw e;
        }
        return new Environment() {
            @Override
            public boolean tearDown(AbstractBuild build, BuildListener listener) throws IOException {
                try (change) {
                    project.setJDK(original == null ? systemDefault : original);
                    change.commit();
                }
                listener.getLogger().println("[JDK Parameter]: Restored job JDK");
                return true;
            }
        };
    }
}
