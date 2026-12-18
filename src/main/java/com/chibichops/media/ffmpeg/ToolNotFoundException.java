package com.chibichops.media.ffmpeg;

import java.util.List;

/**
 * One or more required command-line tools are not installed or not reachable.
 */
public class ToolNotFoundException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String[] missingTools;

    public ToolNotFoundException(List<String> missingTools) {
        super("Required tools not found: " + String.join(", ", missingTools));
        this.missingTools = missingTools.toArray(String[]::new);
    }

    public List<String> missingTools() {
        return List.of(missingTools);
    }
}
