package com.datalex.jdkparameter;

import hudson.Extension;
import hudson.model.JDK;
import hudson.model.ParameterValue;
import hudson.model.SimpleParameterDefinition;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import jenkins.model.Jenkins;
import net.sf.json.JSONObject;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.HttpResponses;
import org.kohsuke.stapler.StaplerRequest2;

/**
 * Created with IntelliJ IDEA.
 * User: barisbatiege
 * Date: 6/14/13
 * Time: 10:53 AM
 * To change this template use File | Settings | File Templates.
 */
public class JavaParameterDefinition extends SimpleParameterDefinition {

    private static final Logger LOGGER = Logger.getLogger(JavaParameterDefinition.class.getName());

    public static final String DEFAULT_JDK = "(Default)";
    public static final String ALL_JDK = "(All)";
    public final String defaultJDK;
    public final List<String> allowedJDKs;

    @DataBoundConstructor
    public JavaParameterDefinition(String name, String description, String defaultJDK, List<String> allowedJDKs) {
        super(name, description);
        this.defaultJDK = defaultJDK;
        if (allowedJDKs.contains(ALL_JDK)) {
            this.allowedJDKs = Arrays.asList(ALL_JDK);
        } else {
            this.allowedJDKs = new ArrayList<>(allowedJDKs);
        }
    }

    // gets the names of configured JDKs
    public static List<String> getJDKNames() {
        List<String> result = getJDKSasStrings();
        Collections.sort((result));
        result.add(0, DEFAULT_JDK);
        result.add(0, ALL_JDK);
        return result;
    }

    public static List<String> getJDKNamesDefault() {
        List<String> result = getJDKSasStrings();
        result.add(0, DEFAULT_JDK);
        return result;
    }

    protected static List<String> getJDKSasStrings() {
        List<JDK> jdkList = Jenkins.get().getJDKs();
        List<String> result = new ArrayList<String>();
        for (JDK jdk : jdkList) {
            result.add(jdk.getName());
        }
        return result;
    }

    public List<String> getAllowedJDKs() {
        return allowedJDKs;
    }

    private boolean isAllowed(String name) {
        return name.equals(defaultJDK) || allowedJDKs.contains(ALL_JDK) || allowedJDKs.contains(name);
    }

    public List<String> getDisplayableJDKs() {
        List<String> jdks = getJDKNamesDefault();
        jdks.removeIf(jdk -> !isAllowed(jdk));
        for (String jdk : allowedJDKs) {
            if (!ALL_JDK.equals(jdk) && !jdks.contains(jdk)) {
                LOGGER.log(Level.INFO, "[JDK Parameter]: {0} is no longer configured in Jenkins.", jdk);
            }
        }
        Collections.sort(jdks);
        return jdks;
    }

    public String getDefaultJDK() {
        return defaultJDK;
    }

    @Override
    public JavaParameterDefinition copyWithDefaultValue(ParameterValue value) {
        if (!(value instanceof JavaParameterValue previous) || !getName().equals(value.getName())) {
            return this;
        }
        String selection = previous.getSelectedJDK();
        List<String> choices = getDisplayableJDKs();
        if (!choices.contains(selection)) {
            return this;
        }
        // An explicitly configured default can be selectable even when not in allowedJDKs.
        return new JavaParameterDefinition(
                getName(), getDescription(), selection, allowedJDKs.contains(ALL_JDK) ? allowedJDKs : choices);
    }

    @Override
    public JavaParameterValue getDefaultParameterValue() {
        if (defaultJDK == null || defaultJDK.isBlank()) {
            return null;
        }
        return new JavaParameterValue(getName(), getDescription(), defaultJDK);
    }

    // gets the list of JDKs to put in "selectable JDKs" array in job config, includes the base JDKs from jenkins
    public List<String> getSelectableJDKNames() {
        return getJDKSasStrings();
    }

    @Override
    public ParameterValue createValue(StaplerRequest2 req, JSONObject jo) {
        try {
            return createValue(jo.optString("selectedJDK"));
        } catch (IllegalArgumentException e) {
            // The selected installation may have been removed since the form was loaded.
            throw HttpResponses.errorWithoutStack(
                    400, "Select an available JDK. Check the JDKs configured for this job.");
        }
    }

    @Override
    public JavaParameterValue createValue(String value) {
        if (value == null
                || !isAllowed(value)
                || (!DEFAULT_JDK.equals(value) && Jenkins.get().getJDK(value) == null)) {
            throw new IllegalArgumentException("Invalid JDK selection for parameter " + getName());
        }
        return new JavaParameterValue(getName(), getDescription(), value);
    }

    @Extension
    public static class DescriptorImpl extends ParameterDescriptor {

        @Override
        public String getDisplayName() {
            return "JDK Parameter";
        }
    }
}
