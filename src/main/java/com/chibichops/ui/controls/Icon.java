package com.chibichops.ui.controls;

/**
 * The application's icons, as SVG paths on a 24x24 grid. Outline icons are drawn with a 2-unit stroke
 * and round ends; solid icons are filled.
 */
public enum Icon {

    SCISSORS(false, "M9 6A3 3 0 1 1 3 6A3 3 0 1 1 9 6Z M9 18A3 3 0 1 1 3 18A3 3 0 1 1 9 18Z"
            + " M8.3 8.3L12 12 M20 4L8.3 15.7 M14.6 14.6L20 20"),
    PLAY(true, "M7.5 4.8C7.5 4 8.4 3.5 9.1 3.9L19.4 10.8C20 11.2 20 12.8 19.4 13.2L9.1 20.1"
            + "C8.4 20.5 7.5 20 7.5 19.2Z"),
    PLAY_OUTLINE(false, "M7 4.5L19 12L7 19.5Z"),
    PAUSE(true, "M6.5 4.5H10V19.5H6.5Z M14 4.5H17.5V19.5H14Z"),
    VOLUME(false, "M4 9.5H7.5L12 5.5V18.5L7.5 14.5H4Z M15.5 9A4 4 0 0 1 15.5 15 M18.5 6.5A7.5 7.5 0 0 1 18.5 17.5"),
    MUTED(false, "M4 9.5H7.5L12 5.5V18.5L7.5 14.5H4Z M16 9.5L21 14.5 M21 9.5L16 14.5"),
    FOLDER(false, "M3 7.5A1.5 1.5 0 0 1 4.5 6H9L11 8.5H19.5A1.5 1.5 0 0 1 21 10V17.5"
            + "A1.5 1.5 0 0 1 19.5 19H4.5A1.5 1.5 0 0 1 3 17.5Z"),
    UPLOAD(false, "M12 15V4 M7.5 8.5L12 4L16.5 8.5 M4 15V18.5A1.5 1.5 0 0 0 5.5 20H18.5A1.5 1.5 0 0 0 20 18.5V15"),
    CHECK(false, "M5 12.5L9.5 17L19 7.5"),
    PLUS(false, "M12 5V19 M5 12H19"),
    CLOSE(false, "M6.5 6.5L17.5 17.5 M17.5 6.5L6.5 17.5"),
    TRASH(false, "M4 7H20 M9 7V4H15V7 M6.5 7L7.5 20H16.5L17.5 7 M10 11V16 M14 11V16");

    /** Side of the square grid the paths are drawn on. */
    public static final double GRID = 24;

    private final boolean filled;
    private final String path;

    Icon(boolean filled, String path) {
        this.filled = filled;
        this.path = path;
    }

    public boolean isFilled() {
        return filled;
    }

    public String path() {
        return path;
    }
}
