# Automatic release builds

The workflow in `workflows/release.yml` builds a reobfuscated mod JAR on pushes
and publishes it as a GitHub Release. `1.7.10` builds Minecraft 1.7.10; `master`
builds Minecraft 1.12.2. Each run uses a unique tag containing the Minecraft
version, run ID and attempt. Releases are not marked as the repository's
"latest" release. A failed build does not publish a release.

GitHub only runs a push workflow when the workflow file is present in the branch
being pushed. Merge this change into `1.7.10` and copy the same workflow into
`master` (for example, via a separate pull request) to enable both branches.
Enable GitHub Actions and allow workflows to write repository contents. The
workflow can also be started manually on either supported branch.

These versions use legacy ForgeGradle and external Maven repositories. Builds
need those repositories and the Gradle wrapper distribution to remain
available. The JARs are unsigned unless the build is separately configured for
signing. Check the Actions log if dependency resolution or the build fails.
