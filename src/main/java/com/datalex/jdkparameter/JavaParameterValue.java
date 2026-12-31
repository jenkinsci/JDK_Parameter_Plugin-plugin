package com.datalex.jdkparameter;

import hudson.model.AbstractBuild;
import hudson.model.JDK;
import hudson.model.ParameterValue;
import hudson.tasks.BuildWrapper;
import java.util.Objects;
import jenkins.model.Jenkins;
import org.kohsuke.stapler.DataBoundConstructor;

/**
 * Created with IntelliJ IDEA.
 * User: barisbatiege
 * Date: 6/14/13
 * Time: 11:28 AM
 * To change this template use File | Settings | File Templates.
 */
public class JavaParameterValue extends ParameterValue {

    private String selectedJDK;

    @DataBoundConstructor
    public JavaParameterValue(String name, String description, String selectedJDK) {
        super(name, description);
        this.selectedJDK = selectedJDK;
    }

    public String getSelectedJDK() {
        return selectedJDK;
    }

    public void setSelectedJDK(String selectedJDK) {
        this.selectedJDK = selectedJDK;
    }

    @Override
    public String getValue() {
        return selectedJDK;
    }

    @Override
    public boolean equals(Object other) {
        return super.equals(other) && Objects.equals(selectedJDK, ((JavaParameterValue) other).selectedJDK);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), selectedJDK);
    }

    @Override
    public BuildWrapper createBuildWrapper(AbstractBuild<?, ?> build) {
        if (selectedJDK == null || selectedJDK.isBlank()) {
            return null;
        }
        JDK selected = Jenkins.get().getJDK(selectedJDK);
        if (selected == null && !JavaParameterDefinition.DEFAULT_JDK.equals(selectedJDK)) {
            // Preserve case-insensitive matching for values saved by earlier versions.
            for (JDK jdk : Jenkins.get().getJDKs()) {
                if (jdk.getName().equalsIgnoreCase(selectedJDK)) {
                    selected = jdk;
                    break;
                }
            }
        }
        JDK original = build.getProject().getJDK();
        JavaParameterBuildWrapper wrapper = new JavaParameterBuildWrapper();
        wrapper.setOriginalJDK(original == null ? JavaParameterDefinition.DEFAULT_JDK : original.getName());
        wrapper.setJdkIsAvailable(selected != null || JavaParameterDefinition.DEFAULT_JDK.equals(selectedJDK));
        wrapper.setSelectedJDK(selected);
        return wrapper;
    }
}
