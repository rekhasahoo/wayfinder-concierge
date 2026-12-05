package com.wayfinder.mcp;

import java.nio.file.Path;

/** Where the SQLite file lives. A tiny wrapper so tools can be built without Spring in tests. */
public record DbLocation(Path path) {}