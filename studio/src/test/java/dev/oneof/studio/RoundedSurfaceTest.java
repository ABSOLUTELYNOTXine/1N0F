package dev.oneof.studio;

import org.junit.jupiter.api.Test;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class RoundedSurfaceTest {
    @Test
    void roundedPanelClipsItsSquareChildAtTheCorners() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            StudioApplication.RoundedPanel surface = new StudioApplication.RoundedPanel(
                    Color.BLACK, Color.BLACK, 14, BorderFactory.createEmptyBorder()
            );
            JPanel square = new JPanel();
            square.setOpaque(true);
            square.setBackground(Color.RED);
            surface.setLayout(new BorderLayout());
            surface.add(square, BorderLayout.CENTER);
            surface.setSize(100, 64);
            surface.doLayout();

            BufferedImage image = new BufferedImage(100, 64, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            surface.paint(graphics);
            graphics.dispose();

            assertEquals(Color.RED.getRGB(), image.getRGB(50, 32));
            assertNotEquals(Color.RED.getRGB(), image.getRGB(0, 0));
        });
    }

    @Test
    void roundedScrollPaneClipsItsViewportAtTheCorners() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel square = new JPanel();
            square.setOpaque(true);
            square.setBackground(Color.RED);
            square.setPreferredSize(new Dimension(240, 160));

            StudioApplication.RoundedScrollPane scroll = new StudioApplication.RoundedScrollPane(square);
            scroll.setSize(120, 80);
            scroll.doLayout();

            BufferedImage image = new BufferedImage(120, 80, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            scroll.paint(graphics);
            graphics.dispose();

            assertEquals(Color.RED.getRGB(), image.getRGB(60, 40));
            assertNotEquals(Color.RED.getRGB(), image.getRGB(0, 0));
        });
    }
}
