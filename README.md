# JDK Parameter Plugin

Adds a build parameter that allows selecting a configured JDK installation for each build.

## Description

This plugin adds a build parameter that allows setting which JDK should be used for a job on a per-build basis.

The JDKs available for selection can be configured on the job configuration page when the JDK parameter is enabled.

## Configuration

1. Go to **Manage Jenkins → Global Tool Configuration**
2. Configure one or more JDK installations
3. Save the configuration

To use in a job:

1. Open the job configuration page
2. Enable **This build is parameterized**
3. Add parameter → Select **JDK Parameter**
4. Choose the default JDK and allowed JDK selections

## Usage

On the build parameters page, a dropdown list allows selecting which configured JDK should be used for that build.

## Concurrent Maven builds

Jenkins runs one build at a time for each **Maven project** that has a **JDK Parameter**, even if the job allows concurrent builds. A second request waits in the Jenkins queue without occupying an executor. It can start after the first build finishes and restores the job's JDK, including when the first build fails.

Maven Integration reads the JDK from the job configuration. For example, suppose a job normally uses JDK 21 and two builds both request JDK 17. If they overlap, the first build can restore JDK 21 before the second launches Maven. The second build could then run with JDK 21. This is why the queue rule also applies when both requests select the same version.

Other Maven projects can run at the same time. The rule does not apply to Maven projects without this parameter, Freestyle jobs (including Maven build steps), Matrix jobs or Pipelines.

## Pipeline example

Configure a **JDK Parameter** named `buildJdk` in the job as described above.
For this example, set the default and selectable values to named JDK installations, such as `jdk-17` and `jdk-21`.
The `(Default)` option refers to the system Java and is not a tool name.

In a Scripted Pipeline, `params.buildJdk` provides the selected name. Resolve the installation on the agent
and use `withEnv` to set Java for the enclosed steps.

```groovy
node {
    def home = tool name: params.buildJdk, type: 'hudson.model.JDK'
    withEnv(["JAVA_HOME=${home}", "PATH+JDK=${home}/bin"]) {
        if (isUnix()) {
            sh 'java -version'
        } else {
            bat 'java -version'
        }
    }
}
```
