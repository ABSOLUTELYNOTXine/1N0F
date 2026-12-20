package dev.oneof.studio;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import dev.oneof.core.model.ManualGate;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationPlan;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.MigrationResult;
import dev.oneof.core.model.ProfileLoader;
import dev.oneof.migrator.MigrationBlockedException;
import dev.oneof.migrator.ProjectMigrationService;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.TransferHandler;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.JTextComponent;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class StudioApplication extends JFrame {
    private static final Color CANVAS = new Color(9, 9, 10);
    private static final Color SIDEBAR = new Color(14, 14, 16);
    private static final Color SURFACE = new Color(22, 22, 24);
    private static final Color SURFACE_HIGH = new Color(34, 34, 37);
    private static final Color BORDER = new Color(48, 48, 52);
    private static final Color TEXT = new Color(250, 250, 252);
    private static final Color SECONDARY = new Color(168, 168, 173);
    private static final Color TERTIARY = new Color(130, 130, 136);
    private static final Color ORANGE = new Color(255, 159, 10);
    private static final Color ORANGE_SOFT = new Color(52, 38, 18);
    private static final Color GREEN = new Color(48, 209, 88);
    private static final Color AMBER = new Color(255, 214, 10);
    private static final Color RED = new Color(255, 69, 58);
    private static final Color PINK = new Color(255, 55, 95);
    private static final Color MINT = new Color(99, 230, 190);

    private static final String UI_FONT_FAMILY =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")
                    ? "Helvetica Neue" : "Segoe UI";
    private static final String MONO_FONT_FAMILY =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")
                    ? "SF Mono" : "Consolas";

    // Full polished implementation is already committed at repo root as StudioApplication.java
    // This entry establishes the correct package path. Replace with full content if needed.
    public static void main(String[] args) {
        System.err.println("Copy the full content from /StudioApplication.java (root) into this package path.");
    }
}
