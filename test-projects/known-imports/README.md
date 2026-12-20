# Known import fixture

A small source fixture for the first NeoForge-to-Forge profile. It contains one exact mod annotation import that the AST transformer can map.

The build file is intentionally a plain Java fixture. It is not a runnable Minecraft mod and it is not included as a Gradle subproject.

This fixture intentionally uses a dedicated single-project test profile. The production Subterrous profile selects modules by detected loader role and must not be applied to this plain Java test project.
