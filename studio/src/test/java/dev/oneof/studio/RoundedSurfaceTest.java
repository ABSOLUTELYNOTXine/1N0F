package dev.oneof.studio;

import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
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
                    Color.BLACK, Color.BLACK, 14, new EmptyBorder(0, 0, 0, 0)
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
            square.setPreferredSize(new Dimension(120, 80));

            StudioApplication.RoundedScrollPane scroll = new StudioApplication.RoundedScrollPane(square);
            scroll.setHorizontalScrollBarPolicy(StudioApplication.RoundedScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setVerticalScrollBarPolicy(StudioApplication.RoundedScrollPane.VERTICAL_SCROLLBAR_NEVER);
            scroll.setSize(120, 80);
            scroll.doLayout();
            scroll.getViewport().doLayout();

            BufferedImage image = new BufferedImage(120, 80, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            scroll.paint(graphics);
            graphics.dispose();

            int centerX = scroll.getViewport().getX() + scroll.getViewport().getWidth() / 2;
            int centerY = scroll.getViewport().getY() + scroll.getViewport().getHeight() / 2;
            assertEquals(Color.RED.getRGB(), image.getRGB(centerX, centerY));
            assertNotEquals(Color.RED.getRGB(), image.getRGB(0, 0));
        });
    }
}
