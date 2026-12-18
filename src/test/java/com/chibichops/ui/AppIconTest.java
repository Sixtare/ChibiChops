package com.chibichops.ui;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class AppIconTest {

    @Test
    void everyIconSizeIsBundled() throws Exception {
        for (int size : new int[]{16, 32, 48, 64, 128, 256}) {
            try (InputStream data = AppIcon.class.getResourceAsStream(
                    "/com/chibichops/icons/chibichops-" + size + ".png")) {
                assertNotNull(data, "icon " + size);
                assertEquals(size, ImageIO.read(data).getWidth());
            }
        }
    }
}
