package com.chibichops.platform;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.stage.Stage;
import javafx.util.Duration;

/**
 * Makes the title bar dark, to match the application, which JavaFX cannot do by itself.
 * <p>
 * Only loaded on Windows: it is the only class of the application that touches native Windows APIs.
 */
final class WindowsWindowThemer implements WindowThemer {

    private static final System.Logger LOG = System.getLogger(WindowsWindowThemer.class.getName());

    /** DwmSetWindowAttribute attribute on Windows 10 builds before 18985. */
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE_LEGACY = 19;
    /** DwmSetWindowAttribute attribute on Windows 10 build 18985 and later. */
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;

    private static final int SWP_NOSIZE = 0x0001;
    private static final int SWP_NOMOVE = 0x0002;
    private static final int SWP_NOZORDER = 0x0004;
    private static final int SWP_FRAMECHANGED = 0x0020;
    private static final int RDW_INVALIDATE = 0x0001;
    private static final int RDW_UPDATENOW = 0x0100;
    private static final int RDW_FRAME = 0x0400;

    private static final Duration FOCUS_BOUNCE_DELAY = Duration.millis(50);

    /** Desktop Window Manager API. */
    private interface Dwmapi extends StdCallLibrary {
        Dwmapi INSTANCE = Native.load("dwmapi", Dwmapi.class, W32APIOptions.DEFAULT_OPTIONS);

        int DwmSetWindowAttribute(WinDef.HWND hwnd, int attribute, Pointer value, int valueSize);
    }

    @Override
    public void apply(Stage stage) {
        // Deferred so that the native window exists and carries the stage title.
        Platform.runLater(() -> applyDarkTitleBar(stage));
    }

    private static void applyDarkTitleBar(Stage stage) {
        try {
            WinDef.HWND hwnd = findWindow(stage);
            if (hwnd == null) {
                LOG.log(System.Logger.Level.WARNING, "Native window not found; title bar theme not applied");
                return;
            }
            Memory value = new Memory(4);
            value.setInt(0, 1);
            int result = Dwmapi.INSTANCE.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, value, 4);
            if (result != 0) {
                result = Dwmapi.INSTANCE.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE_LEGACY, value, 4);
            }
            if (result == 0) {
                redrawTitleBar(hwnd);
            } else {
                LOG.log(System.Logger.Level.WARNING, "DwmSetWindowAttribute failed with code {0}", result);
            }
        } catch (RuntimeException | LinkageError e) {
            LOG.log(System.Logger.Level.WARNING, "Could not apply the title bar theme", e);
        }
    }

    /** Windows only repaints the title bar after a frame change and a focus change. */
    private static void redrawTitleBar(WinDef.HWND hwnd) {
        User32 user32 = User32.INSTANCE;
        user32.SetWindowPos(hwnd, null, 0, 0, 0, 0, SWP_FRAMECHANGED | SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER);
        user32.RedrawWindow(hwnd, null, null, new WinDef.DWORD(RDW_FRAME | RDW_UPDATENOW | RDW_INVALIDATE));
        user32.SetForegroundWindow(user32.GetDesktopWindow());
        PauseTransition refocus = new PauseTransition(FOCUS_BOUNCE_DELAY);
        refocus.setOnFinished(event -> user32.SetForegroundWindow(hwnd));
        refocus.play();
    }

    private static WinDef.HWND findWindow(Stage stage) {
        String title = stage.getTitle();
        if (title != null && !title.isEmpty()) {
            WinDef.HWND hwnd = User32.INSTANCE.FindWindow(null, title);
            if (hwnd != null) {
                return hwnd;
            }
        }
        return User32.INSTANCE.GetForegroundWindow();
    }
}
