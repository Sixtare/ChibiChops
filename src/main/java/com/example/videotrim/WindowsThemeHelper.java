package com.example.videotrim;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.WinReg;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import javafx.application.Platform;
import javafx.stage.Stage;

/**
 * Helper class para aplicar o tema do Windows (claro/escuro) na barra de título
 */
public class WindowsThemeHelper {

    // Constantes para DwmSetWindowAttribute
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE_OLD = 19; // Windows 10 builds antigas
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;     // Windows 10 build 18985+
    private static final int DWMWA_CAPTION_COLOR = 35;               // Windows 11 (cor da barra)

    // Constantes para SetWindowPos
    private static final int SWP_FRAMECHANGED = 0x0020;
    private static final int SWP_NOMOVE = 0x0002;
    private static final int SWP_NOSIZE = 0x0001;
    private static final int SWP_NOZORDER = 0x0004;

    // Interface para dwmapi.dll
    public interface Dwmapi extends StdCallLibrary {
        Dwmapi INSTANCE = Native.load("dwmapi", Dwmapi.class, W32APIOptions.DEFAULT_OPTIONS);

        int DwmSetWindowAttribute(
            WinDef.HWND hwnd,
            int dwAttribute,
            Pointer pvAttribute,
            int cbAttribute
        );
    }

    /**
     * Aplica o tema do sistema (claro/escuro) na barra de título da janela
     * @param stage Stage do JavaFX
     */
    public static void applySystemTheme(Stage stage) {
        if (!isWindows()) return;

        boolean isDarkMode = isWindowsDarkModeEnabled();

        // Espera a janela estar visível para aplicar o tema
        if (stage.isShowing()) {
            Platform.runLater(() -> applyDarkMode(stage, isDarkMode));
        } else {
            stage.setOnShown(event -> {
                Platform.runLater(() -> applyDarkMode(stage, isDarkMode));
            });
        }
    }

    /**
     * Força o modo escuro na barra de título
     * @param stage Stage do JavaFX
     */
    public static void enableDarkTitleBar(Stage stage) {
        if (!isWindows()) return;

        if (stage.isShowing()) {
            Platform.runLater(() -> applyDarkMode(stage, true));
        } else {
            stage.setOnShown(event -> Platform.runLater(() -> applyDarkMode(stage, true)));
        }
    }

    /**
     * Força o modo claro na barra de título
     * @param stage Stage do JavaFX
     */
    public static void enableLightTitleBar(Stage stage) {
        if (!isWindows()) return;

        if (stage.isShowing()) {
            Platform.runLater(() -> applyDarkMode(stage, false));
        } else {
            stage.setOnShown(event -> Platform.runLater(() -> applyDarkMode(stage, false)));
        }
    }

    private static void applyDarkMode(Stage stage, boolean darkMode) {
        try {
            // Obtém o handle da janela nativa
            long hwndLong = getWindowHandle(stage);
            if (hwndLong == 0) {
                System.err.println("Não foi possível obter o handle da janela");
                return;
            }

            WinDef.HWND hwnd = new WinDef.HWND(Pointer.createConstant(hwndLong));

            // Cria ponteiro com o valor booleano (4 bytes)
            com.sun.jna.Memory value = new com.sun.jna.Memory(4);
            value.setInt(0, darkMode ? 1 : 0);

            // Tenta o atributo mais recente primeiro (Windows 10 build 18985+)
            int result = Dwmapi.INSTANCE.DwmSetWindowAttribute(
                hwnd,
                DWMWA_USE_IMMERSIVE_DARK_MODE,
                value,
                4
            );

            // Se falhar, tenta o atributo antigo (Windows 10 builds mais antigas)
            if (result != 0) {
                result = Dwmapi.INSTANCE.DwmSetWindowAttribute(
                    hwnd,
                    DWMWA_USE_IMMERSIVE_DARK_MODE_OLD,
                    value,
                    4
                );
            }

            if (result == 0) {
                System.out.println("Tema da barra de título aplicado: " + (darkMode ? "escuro" : "claro"));

                // Força a janela a redesenhar a barra de título
                forceRedrawTitleBar(hwnd);
            } else {
                System.err.println("Falha ao aplicar tema. Código: " + result);
            }

        } catch (Exception e) {
            System.err.println("Erro ao aplicar tema na barra de título: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Força o Windows a redesenhar a barra de título
     */
    private static void forceRedrawTitleBar(WinDef.HWND hwnd) {
        try {
            // Força atualização do frame da janela
            User32.INSTANCE.SetWindowPos(
                hwnd,
                null,
                0, 0, 0, 0,
                SWP_FRAMECHANGED | SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER
            );

            // Força redesenho completo da janela
            User32.INSTANCE.RedrawWindow(hwnd, null, null,
                new WinDef.DWORD(0x0400 | 0x0100 | 0x0001)); // RDW_FRAME | RDW_UPDATENOW | RDW_INVALIDATE

            // Simula perda e recuperação de foco para forçar atualização visual
            WinDef.HWND desktop = User32.INSTANCE.GetDesktopWindow();
            User32.INSTANCE.SetForegroundWindow(desktop);

            // Pequeno delay antes de retomar o foco
            try { Thread.sleep(50); } catch (InterruptedException ignored) {}

            User32.INSTANCE.SetForegroundWindow(hwnd);

        } catch (Exception e) {
            System.err.println("Erro ao forçar redesenho: " + e.getMessage());
        }
    }

    private static long getWindowHandle(Stage stage) {
        // Método 1: Usando User32 FindWindow pelo título da janela
        try {
            String title = stage.getTitle();
            if (title != null && !title.isEmpty()) {
                WinDef.HWND hwnd = User32.INSTANCE.FindWindow(null, title);
                if (hwnd != null) {
                    long handle = Pointer.nativeValue(hwnd.getPointer());
                    if (handle != 0) {
                        System.out.println("Handle obtido via FindWindow: " + handle);
                        return handle;
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("FindWindow falhou: " + e.getMessage());
        }

        // Método 2: Usando reflection com WindowHelper (JavaFX 17+)
        try {
            Class<?> windowHelperClass = Class.forName("com.sun.javafx.stage.WindowHelper");
            Object peer = windowHelperClass.getMethod("getPeer", javafx.stage.Window.class).invoke(null, stage);
            if (peer != null) {
                long handle = (Long) peer.getClass().getMethod("getRawHandle").invoke(peer);
                if (handle != 0) {
                    System.out.println("Handle obtido via WindowHelper: " + handle);
                    return handle;
                }
            }
        } catch (Exception e) {
            System.err.println("WindowHelper falhou: " + e.getMessage());
        }

        // Método 3: Usando GetForegroundWindow (janela em foco)
        try {
            WinDef.HWND hwnd = User32.INSTANCE.GetForegroundWindow();
            if (hwnd != null) {
                long handle = Pointer.nativeValue(hwnd.getPointer());
                if (handle != 0) {
                    System.out.println("Handle obtido via GetForegroundWindow: " + handle);
                    return handle;
                }
            }
        } catch (Exception e) {
            System.err.println("GetForegroundWindow falhou: " + e.getMessage());
        }

        return 0;
    }

    /**
     * Verifica se o Windows está usando modo escuro
     */
    public static boolean isWindowsDarkModeEnabled() {
        try {
            // Lê a configuração do registro do Windows
            int value = Advapi32Util.registryGetIntValue(
                WinReg.HKEY_CURRENT_USER,
                "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                "AppsUseLightTheme"
            );
            // Se AppsUseLightTheme = 0, está usando modo escuro
            return value == 0;
        } catch (Exception e) {
            // Se não conseguir ler, assume modo claro
            return false;
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }
}
