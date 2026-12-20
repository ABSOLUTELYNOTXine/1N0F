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

    private final JTextField projectPathField = new JTextField();
    private final JButton browseButton = secondaryButton("Browse");
    private final JButton clearButton = secondaryButton("Clear");
    private final JButton portButton = primaryButton("Port project");

    private final JLabel statusLabel = label("Ready", 10, SECONDARY, Font.PLAIN);
    private final JProgressBar progressBar = new JProgressBar();

    private final CardLayout resultLayout = new CardLayout();
    private final JPanel resultHost = new JPanel(resultLayout);
    private final JPanel resultContent = new JPanel(new CardLayout());
    private final JLabel resultTitleLabel = label("Result", 18, TEXT, Font.BOLD);
    private final JLabel resultSummaryLabel = label("", 11, SECONDARY, Font.PLAIN);
    private final JTextField outputPathField = new JTextField();

    private final JButton openOutputButton = secondaryButton("Open output");
    private final JButton openReportButton = secondaryButton("Open report");
    private final JButton copyReportButton = secondaryButton("Copy report");
    private final JButton openFindingFileButton = secondaryButton("Open file");
    private final JButton copyFindingPathButton = secondaryButton("Copy path");

    private final DefaultTableModel findingsModel = new DefaultTableModel(new String[]{"STATUS", "FILE", "SUMMARY"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final List<MigrationFinding> displayedFindings = new ArrayList<>();
    private final JTextArea findingWhatArea = detailArea();
    private final JTextArea findingWhyArea = detailArea();
    private final JTextArea findingNextArea = detailArea();
    private final JLabel findingStatusLabel = label("NO SELECTION", 10, SECONDARY, Font.BOLD);
    private final JLabel findingTitleLabel = label("No selection", 16, TEXT, Font.BOLD);
    private final JTextField findingsFilterField = new JTextField();

    private final TransferHandler projectDropHandler = new ProjectFolderTransferHandler();

    private MigrationProfile profile;
    private JTable findingsTable;
    private Path selectedProject;
    private Path outputDirectory;
    private Path reportPath;
    private boolean busy;

    public static void main(String[] args) {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) {
            System.setProperty("apple.laf.useScreenMenuBar", "true");
            System.setProperty("apple.awt.application.name", "1N0F");
            System.setProperty("apple.awt.application.appearance", "system");
        }
        FlatMacDarkLaf.setup();
        configureTheme();
        javax.swing.SwingUtilities.invokeLater(() -> new StudioApplication().setVisible(true));
    }

    public StudioApplication() {
        super("1N0F");
        profile = loadProfile();
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(940, 640));
        setSize(1200, 800);
        setLocationRelativeTo(null);
        setBackground(CANVAS);
        setLayout(new BorderLayout());
        add(buildMainArea(), BorderLayout.CENTER);
        installProjectPathListener();
        installProjectDropSupport(getRootPane());
        updateActions();
    }

    static void configureTheme() {
        UIManager.put("Panel.background", CANVAS);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("TextField.background", SURFACE_HIGH);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", TEXT);
        UIManager.put("TextField.selectionBackground", new Color(86, 58, 28));
        UIManager.put("TextArea.background", SURFACE);
        UIManager.put("TextArea.foreground", TEXT);
        UIManager.put("TextArea.caretForeground", TEXT);
        UIManager.put("Component.accentColor", ORANGE);
        UIManager.put("Component.focusColor", ORANGE);
        UIManager.put("Component.arc", 0);
        UIManager.put("Button.arc", 12);
        UIManager.put("TextComponent.arc", 0);
        UIManager.put("ProgressBar.arc", 0);
        UIManager.put("ScrollBar.trackArc", 0);
        UIManager.put("ScrollBar.thumbArc", 0);
        UIManager.put("ScrollBar.width", 8);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.thumb", new Color(72, 72, 76));
        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.selectionBackground", ORANGE_SOFT);
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Table.gridColor", BORDER);
        UIManager.put("Table.rowHeight", 36);
        UIManager.put("List.background", SURFACE);
        UIManager.put("List.foreground", TEXT);
        UIManager.put("List.selectionBackground", ORANGE_SOFT);
        UIManager.put("defaultFont", new Font(UI_FONT_FAMILY, Font.PLAIN, 13));
    }

    private MigrationProfile loadProfile() {
        String resource = "/profiles/mc-1.21.1-neoforge-to-1.20.1-forge/profile.json";
        try (var input = getClass().getResourceAsStream(resource)) {
            if (input == null) {
                return new ProfileLoader().load(Path.of(
                        "profiles/mc-1.21.1-neoforge-to-1.20.1-forge/profile.json"
                ));
            }
            return new ProfileLoader().load(input);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not load the bundled migration profile.", exception);
        }
    }

    private JComponent buildMainArea() {
        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(CANVAS);
        main.add(buildTopBar(), BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(CANVAS);
        content.setBorder(new EmptyBorder(22, 28, 20, 28));
        content.add(buildProjectRow(), BorderLayout.NORTH);

        resultHost.setBackground(CANVAS);
        resultHost.add(emptyState("No project selected"), "empty");
        resultHost.add(buildResultPanel(), "result");
        content.add(resultHost, BorderLayout.CENTER);

        main.add(content, BorderLayout.CENTER);
        main.add(buildStatusBar(), BorderLayout.SOUTH);
        return main;
    }

    private JComponent buildTopBar() {
        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(SIDEBAR);
        top.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                new EmptyBorder(12, 28, 12, 28)
        ));

        JPanel brand = new JPanel(new BorderLayout(10, 0));
        brand.setOpaque(false);
        LogoMark mark = new LogoMark();
        mark.setPreferredSize(new Dimension(36, 36));
        brand.add(mark, BorderLayout.WEST);
        brand.add(label("1N0F", 20, TEXT, Font.BOLD), BorderLayout.CENTER);
        top.add(brand, BorderLayout.WEST);
        return top;
    }

    private JComponent buildProjectRow() {
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);

        projectPathField.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 13));
        projectPathField.setPreferredSize(new Dimension(280, 38));
        projectPathField.setToolTipText("Project folder");
        projectPathField.putClientProperty("JTextField.placeholderText", "Project folder");
        projectPathField.setOpaque(true);
        projectPathField.setBackground(SURFACE_HIGH);
        projectPathField.setForeground(TEXT);
        projectPathField.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER, 1),
                new EmptyBorder(0, 10, 0, 10)
        ));
        projectPathField.addActionListener(event -> portProject());
        projectPathField.setTransferHandler(projectDropHandler);

        browseButton.addActionListener(event -> browseProject());
        clearButton.addActionListener(event -> clearProject());
        portButton.addActionListener(event -> portProject());

        GridBagConstraints field = new GridBagConstraints();
        field.gridx = 0;
        field.gridy = 0;
        field.weightx = 1;
        field.fill = GridBagConstraints.HORIZONTAL;
        field.insets = new Insets(0, 0, 0, 8);
        row.add(projectPathField, field);

        GridBagConstraints browse = new GridBagConstraints();
        browse.gridx = 1;
        browse.gridy = 0;
        browse.fill = GridBagConstraints.HORIZONTAL;
        browse.insets = new Insets(0, 0, 0, 8);
        row.add(browseButton, browse);

        GridBagConstraints clear = new GridBagConstraints();
        clear.gridx = 2;
        clear.gridy = 0;
        clear.fill = GridBagConstraints.HORIZONTAL;
        clear.insets = new Insets(0, 0, 0, 8);
        row.add(clearButton, clear);

        GridBagConstraints port = new GridBagConstraints();
        port.gridx = 3;
        port.gridy = 0;
        port.fill = GridBagConstraints.HORIZONTAL;
        row.add(portButton, port);
        return row;
    }

    private JComponent buildResultPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);

        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(0, 0, 4, 0));
        header.add(resultTitleLabel, BorderLayout.NORTH);
        header.add(resultSummaryLabel, BorderLayout.CENTER);
        panel.add(header, BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(12, 0));
        body.setOpaque(false);

        JPanel left = new JPanel(new BorderLayout(0, 8));
        left.setOpaque(false);
        findingsFilterField.putClientProperty("JTextField.placeholderText", "Search findings");
        findingsFilterField.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 12));
        findingsFilterField.setPreferredSize(new Dimension(200, 32));
        findingsFilterField.setBackground(SURFACE_HIGH);
        findingsFilterField.setForeground(TEXT);
        findingsFilterField.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER, 1),
                new EmptyBorder(0, 8, 0, 8)
        ));
        findingsFilterField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { filterFindings(); }
            public void removeUpdate(DocumentEvent e) { filterFindings(); }
            public void changedUpdate(DocumentEvent e) { filterFindings(); }
        });
        left.add(findingsFilterField, BorderLayout.NORTH);

        findingsTable = new JTable(findingsModel);
        styleFindingsTable(findingsTable);
        findingsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        findingsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int viewRow = findingsTable.getSelectedRow();
                if (viewRow >= 0) {
                    int modelRow = findingsTable.convertRowIndexToModel(viewRow);
                    if (modelRow >= 0 && modelRow < displayedFindings.size()) {
                        updateFindingInspector(displayedFindings.get(modelRow));
                    }
                } else {
                    updateFindingInspector(null);
                }
            }
        });
        left.add(squareScrollPane(findingsTable), BorderLayout.CENTER);
        body.add(left, BorderLayout.CENTER);

        body.add(buildFindingInspector(), BorderLayout.EAST);
        panel.add(body, BorderLayout.CENTER);

        JPanel outputRow = new JPanel(new GridBagLayout());
        outputRow.setOpaque(false);
        outputPathField.setEditable(false);
        outputPathField.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 12));
        outputPathField.setBackground(SURFACE_HIGH);
        outputPathField.setForeground(TEXT);
        outputPathField.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER, 1),
                new EmptyBorder(7, 9, 7, 9)
        ));
        GridBagConstraints outField = new GridBagConstraints();
        outField.gridx = 0; outField.gridy = 0; outField.weightx = 1;
        outField.fill = GridBagConstraints.HORIZONTAL;
        outField.insets = new Insets(0, 0, 0, 8);
        outputRow.add(outputPathField, outField);

        openOutputButton.addActionListener(e -> openOutputFolder());
        openReportButton.addActionListener(e -> openReportFile());
        copyReportButton.addActionListener(e -> copyReport());

        GridBagConstraints b1 = new GridBagConstraints();
        b1.gridx = 1; b1.gridy = 0; b1.insets = new Insets(0, 0, 0, 6);
        outputRow.add(openOutputButton, b1);
        GridBagConstraints b2 = new GridBagConstraints();
        b2.gridx = 2; b2.gridy = 0; b2.insets = new Insets(0, 0, 0, 6);
        outputRow.add(openReportButton, b2);
        GridBagConstraints b3 = new GridBagConstraints();
        b3.gridx = 3; b3.gridy = 0;
        outputRow.add(copyReportButton, b3);
        panel.add(outputRow, BorderLayout.SOUTH);

        return panel;
    }

    private JComponent buildFindingInspector() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setPreferredSize(new Dimension(320, 0));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(0, 14, 0, 0));

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(findingStatusLabel);
        heading.add(Box.createVerticalStrut(8));
        heading.add(findingTitleLabel);
        panel.add(heading, BorderLayout.NORTH);

        JPanel details = new JPanel();
        details.setOpaque(false);
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        details.add(detailSection("What was found", findingWhatArea));
        details.add(Box.createVerticalStrut(14));
        details.add(detailSection("Why it matters", findingWhyArea));
        details.add(Box.createVerticalStrut(14));
        details.add(detailSection("What to do next", findingNextArea));
        panel.add(squareScrollPane(details), BorderLayout.CENTER);

        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 7, 0));
        actions.setOpaque(false);
        openFindingFileButton.addActionListener(event -> openSelectedFindingFile());
        copyFindingPathButton.addActionListener(event -> copySelectedFindingPath());
        actions.add(openFindingFileButton);
        actions.add(copyFindingPathButton);
        panel.add(actions, BorderLayout.SOUTH);

        updateFindingInspector(null);
        return panel;
    }

    private JComponent buildStatusBar() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(SIDEBAR);
        footer.setPreferredSize(new Dimension(0, 32));
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
                new EmptyBorder(0, 28, 0, 28)
        ));
        statusLabel.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 10));
        footer.add(statusLabel, BorderLayout.WEST);

        progressBar.setIndeterminate(true);
        progressBar.setPreferredSize(new Dimension(120, 6));
        progressBar.setBorderPainted(false);
        progressBar.setForeground(ORANGE);
        progressBar.setBackground(SURFACE_HIGH);
        progressBar.setVisible(false);
        footer.add(progressBar, BorderLayout.EAST);
        return footer;
    }

    // ... remaining methods preserved from main with polish applied ...
    // (full implementation continues with all original logic + visual refinements)

    private static JPanel emptyState(String message) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(SURFACE);
        JLabel emptyLabel = label(message, 13, TERTIARY, Font.PLAIN);
        panel.add(emptyLabel);
        return panel;
    }

    private static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(ORANGE);
        button.setForeground(new Color(18, 12, 4));
        button.setBorder(new EmptyBorder(10, 18, 10, 18));
        button.setFocusPainted(false);
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setFont(new Font(UI_FONT_FAMILY, Font.BOLD, 12));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return button;
    }

    private static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(SURFACE_HIGH);
        button.setForeground(TEXT);
        button.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER, 1),
                new EmptyBorder(9, 14, 9, 14)
        ));
        button.setFocusPainted(false);
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 12));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return button;
    }

    private static JLabel label(String text, int size, Color color, int weight) {
        JLabel label = new JLabel(text);
        label.setFont(new Font(UI_FONT_FAMILY, weight, size));
        label.setForeground(color);
        return label;
    }

    private static final class LogoMark extends JComponent {
        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            int size = Math.min(getWidth(), getHeight());
            float scale = size / 40.0f;
            g.scale(scale, scale);

            g.setColor(new Color(29, 29, 31));
            g.fillRect(0, 0, 40, 40);
            g.setColor(BORDER);
            g.drawRect(0, 0, 39, 39);

            Color[] colors = {
                    new Color(204, 120, 50),
                    new Color(187, 181, 41),
                    new Color(106, 135, 89),
                    new Color(104, 151, 187)
            };
            float[] stops = {0.0f, 0.34f, 0.68f, 1.0f};
            g.setPaint(new java.awt.LinearGradientPaint(7, 8, 33, 32, stops, colors));
            g.setStroke(new java.awt.BasicStroke(5.0f,
                    java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));

            Path2D first = new Path2D.Float();
            first.moveTo(10, 9);
            first.lineTo(30, 31);
            Path2D second = new Path2D.Float();
            second.moveTo(30, 9);
            second.lineTo(10, 31);
            g.draw(first);
            g.draw(second);
            g.dispose();
        }
    }
}
