package dev.oneof.studio;

import com.formdev.flatlaf.FlatDarkLaf;
import dev.oneof.core.model.ManualGate;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationPlan;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.MigrationResult;
import dev.oneof.core.model.ProfileLoader;
import dev.oneof.core.model.ProjectFile;
import dev.oneof.core.model.ProjectSnapshot;
import dev.oneof.core.model.SymbolMapping;
import dev.oneof.migrator.MigrationBlockedException;
import dev.oneof.migrator.ProjectMigrationService;
import dev.oneof.scanner.ProjectScanner;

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
import javax.swing.SwingConstants;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.AbstractBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class StudioApplication extends JFrame {
    private static final Color CANVAS = new Color(11, 11, 12);
    private static final Color SIDEBAR = new Color(17, 17, 19);
    private static final Color SURFACE = new Color(25, 25, 27);
    private static final Color SURFACE_HIGH = new Color(38, 38, 41);
    private static final Color BORDER = new Color(55, 55, 59);
    private static final Color TEXT = new Color(245, 245, 247);
    private static final Color SECONDARY = new Color(174, 174, 178);
    private static final Color TERTIARY = new Color(142, 142, 147);
    private static final Color ORANGE = new Color(255, 159, 10);
    private static final Color ORANGE_SOFT = new Color(58, 43, 25);
    private static final Color GREEN_SOFT = new Color(27, 48, 34);
    private static final Color RED_SOFT = new Color(59, 31, 31);
    private static final Color GREEN = new Color(48, 209, 88);
    private static final Color AMBER = new Color(255, 214, 10);
    private static final Color RED = new Color(255, 69, 58);
    private static final Color PINK = new Color(255, 55, 95);
    private static final Color MINT = new Color(99, 230, 190);

    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pageHost = new JPanel(pageLayout);
    private final CardLayout findingsContentLayout = new CardLayout();
    private final JPanel findingsContent = new JPanel(findingsContentLayout);
    private final CardLayout filesContentLayout = new CardLayout();
    private final JPanel filesContent = new JPanel(filesContentLayout);
    private RoundedPanel chooseStepCard;
    private RoundedPanel checkStepCard;
    private RoundedPanel copyStepCard;
    private JLabel chooseStepState;
    private JLabel checkStepState;
    private JLabel copyStepState;
    private final JTextField projectPathField = new JTextField();
    private final JLabel statusLabel = new JLabel("READY");
    private final JProgressBar progressBar = new JProgressBar();
    private final JLabel fileValue = metricValue();
    private final JLabel moduleValue = metricValue();
    private final JLabel javaValue = metricValue();
    private final JLabel mappingValue = metricValue();
    private final JPanel metricsStrip = new JPanel(new GridLayout(1, 4, 0, 0));
    private final JLabel analysisSummary = label("Not analysed", 11, SECONDARY, Font.PLAIN);

    private final JButton browseButton = secondaryButton("Choose folder");
    private final JButton analyzeButton = primaryButton("Scan project");
    private final JButton migrateButton = secondaryButton("Create migrated copy");

    private final DefaultTableModel inventoryModel = readOnlyModel(
            "FILE", "TYPE", "MODULE", "SOURCE SET", "SIZE"
    );
    private final DefaultTableModel findingsModel = readOnlyModel(
            "EFFECT", "FILE", "WHAT NEEDS ATTENTION"
    );
    private final JTextArea activityArea = new JTextArea();
    private final JTextArea findingWhatArea = detailArea();
    private final JTextArea findingWhyArea = detailArea();
    private final JTextArea findingNextArea = detailArea();
    private final JTextArea fileDetailArea = detailArea();
    private final JTextArea ruleDetailArea = detailArea();
    private final JLabel findingStatusLabel = label("NO SELECTION", 10, SECONDARY, Font.BOLD);
    private final JLabel findingTitleLabel = label("Select an item", 18, TEXT, Font.BOLD);
    private final JLabel fileTitleLabel = label("Select a file", 18, TEXT, Font.BOLD);
    private final JLabel ruleTitleLabel = label("Select a rule", 18, TEXT, Font.BOLD);
    private final JButton openFindingFileButton = secondaryButton("Open file");
    private final JButton copyFindingPathButton = secondaryButton("Copy path");
    private final JButton openSelectedFileButton = secondaryButton("Open file");
    private final JButton copySelectedFilePathButton = secondaryButton("Copy path");
    private final JButton copyReportButton = secondaryButton("Copy report");
    private final JButton openReportButton = secondaryButton("Open report");
    private final JTextField findingsFilterField = searchField("Search findings");
    private final JTextField filesFilterField = searchField("Search project files");
    private final List<MigrationFinding> displayedFindings = new ArrayList<>();
    private final List<ProjectFile> displayedFiles = new ArrayList<>();
    private JTable findingsTable;
    private JTable inventoryTable;
    private JTable mappingsTable;
    private TableRowSorter<DefaultTableModel> findingsSorter;
    private TableRowSorter<DefaultTableModel> inventorySorter;
    private Path lastReportPath;

    private final ProjectScanner scanner = new ProjectScanner();
    private final ProjectMigrationService migrationService = new ProjectMigrationService();
    private final List<JButton> navigationButtons = new ArrayList<>();
    private final String[] navigationPages = {"findings", "files", "rules", "activity"};

    private MigrationProfile profile;
    private ProjectSnapshot snapshot;
    private MigrationPlan lastPlan;
    private boolean busy;
    private String activePage = "workspace";

    public static void main(String[] args) {
        FlatDarkLaf.setup();
        configureTheme();
        javax.swing.SwingUtilities.invokeLater(() -> new StudioApplication().setVisible(true));
    }

    public StudioApplication() {
        super("1N0F");
        profile = loadProfile();
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(980, 680));
        setSize(1320, 840);
        setLocationRelativeTo(null);
        setBackground(CANVAS);
        setLayout(new BorderLayout());
        add(buildMainArea(), BorderLayout.CENTER);
        installPages();
        showPage("findings");
        installProjectPathInvalidation();
        updateActions();
    }

    private static void configureTheme() {
        UIManager.put("Panel.background", CANVAS);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("TextField.background", SURFACE_HIGH);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", TEXT);
        UIManager.put("TextField.selectionBackground", new Color(92, 66, 36));
        UIManager.put("Component.accentColor", ORANGE);
        UIManager.put("Component.focusColor", ORANGE);
        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.selectionBackground", ORANGE_SOFT);
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Table.gridColor", BORDER);
        UIManager.put("ScrollPane.background", CANVAS);
        UIManager.put("Component.arc", 20);
        UIManager.put("Button.arc", 20);
        UIManager.put("TextComponent.arc", 18);
        UIManager.put("ScrollBar.trackArc", 999);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("defaultFont", new Font("Segoe UI", Font.PLAIN, 13));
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

        JPanel content = new JPanel(new BorderLayout(0, 18));
        content.setBackground(CANVAS);
        content.setBorder(new EmptyBorder(24, 28, 16, 28));
        content.add(buildProjectHeader(), BorderLayout.NORTH);

        JPanel workArea = new JPanel(new BorderLayout(0, 12));
        workArea.setOpaque(false);
        workArea.add(buildSegmentBar(), BorderLayout.NORTH);
        pageHost.setBackground(CANVAS);
        pageHost.setBorder(new EmptyBorder(0, 0, 0, 0));
        workArea.add(pageHost, BorderLayout.CENTER);
        content.add(workArea, BorderLayout.CENTER);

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
        mark.setPreferredSize(new Dimension(34, 34));
        brand.add(mark, BorderLayout.WEST);
        brand.add(label("1N0F", 19, TEXT, Font.BOLD), BorderLayout.CENTER);
        top.add(brand, BorderLayout.WEST);

        JLabel target = label(
                profile.source().minecraft() + "  →  " + profile.target().minecraft(),
                11, SECONDARY, Font.PLAIN
        );
        top.add(target, BorderLayout.EAST);
        return top;
    }

    private JComponent buildProjectHeader() {
        JPanel header = new JPanel(new BorderLayout(0, 12));
        header.setOpaque(false);

        JPanel titleBlock = new JPanel();
        titleBlock.setOpaque(false);
        titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));

        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        titleRow.add(label("Move your mod to Forge", 27, TEXT, Font.BOLD), BorderLayout.WEST);
        titleRow.add(label("Minecraft 1.21.1 NeoForge  →  1.20.1 Forge", 11, TERTIARY, Font.PLAIN), BorderLayout.EAST);
        titleBlock.add(titleRow);
        titleBlock.add(Box.createVerticalStrut(5));
        titleBlock.add(label(
                "Choose the folder where your mod's files are stored. 1N0F will check it before making a separate Forge copy.",
                12, SECONDARY, Font.PLAIN
        ));
        header.add(titleBlock, BorderLayout.NORTH);

        JPanel sourceRow = new JPanel(new GridBagLayout());
        sourceRow.setOpaque(false);

        projectPathField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        projectPathField.setPreferredSize(new Dimension(240, 42));
        projectPathField.setToolTipText("Choose the folder where your mod's project files are stored.");
        projectPathField.putClientProperty("JTextField.placeholderText", "Choose your mod folder");
        projectPathField.setOpaque(false);
        projectPathField.setBorder(BorderFactory.createCompoundBorder(
                new RoundedLineBorder(BORDER, 20, 1, 11),
                new EmptyBorder(0, 10, 0, 10)
        ));

        browseButton.setText("Choose folder");
        analyzeButton.setText("Check project");
        migrateButton.setText("Create Forge copy");
        browseButton.setToolTipText("Select the folder containing your mod's source code.");
        analyzeButton.setToolTipText("Check the project for changes needed for Forge 1.20.1.");
        migrateButton.setToolTipText("Create a separate copy. Your original folder will stay untouched.");
        browseButton.addActionListener(event -> browseProject());
        analyzeButton.addActionListener(event -> analyzeProject());
        migrateButton.addActionListener(event -> createMigration());

        GridBagConstraints field = new GridBagConstraints();
        field.gridx = 0;
        field.gridy = 0;
        field.weightx = 1;
        field.fill = GridBagConstraints.HORIZONTAL;
        field.insets = new Insets(0, 0, 0, 8);
        sourceRow.add(projectPathField, field);

        GridBagConstraints choose = new GridBagConstraints();
        choose.gridx = 1;
        choose.gridy = 0;
        choose.fill = GridBagConstraints.HORIZONTAL;
        choose.insets = new Insets(0, 0, 0, 8);
        sourceRow.add(browseButton, choose);

        GridBagConstraints analyze = new GridBagConstraints();
        analyze.gridx = 2;
        analyze.gridy = 0;
        analyze.fill = GridBagConstraints.HORIZONTAL;
        analyze.insets = new Insets(0, 0, 0, 8);
        sourceRow.add(analyzeButton, analyze);

        GridBagConstraints migrate = new GridBagConstraints();
        migrate.gridx = 3;
        migrate.gridy = 0;
        migrate.fill = GridBagConstraints.HORIZONTAL;
        sourceRow.add(migrateButton, migrate);
        header.add(sourceRow, BorderLayout.CENTER);

        JPanel lower = new JPanel();
        lower.setOpaque(false);
        lower.setLayout(new BoxLayout(lower, BoxLayout.Y_AXIS));
        lower.add(buildWorkflowStrip());

        metricsStrip.setOpaque(false);
        metricsStrip.setVisible(false);
        metricsStrip.removeAll();
        metricsStrip.add(metricCell("PROJECT FILES", fileValue, ORANGE));
        metricsStrip.add(metricCell("JAVA SOURCE", javaValue, MINT));
        metricsStrip.add(metricCell("MODULES", moduleValue, PINK));
        metricsStrip.add(metricCell("AUTO CHANGES", mappingValue, GREEN));
        lower.add(Box.createVerticalStrut(10));
        lower.add(metricsStrip);
        header.add(lower, BorderLayout.SOUTH);
        return header;
    }

    private JComponent buildWorkflowStrip() {
        JPanel strip = new JPanel(new GridLayout(1, 3, 10, 0));
        strip.setOpaque(false);

        chooseStepState = label("START HERE", 9, ORANGE, Font.BOLD);
        checkStepState = label("WAITING", 9, TERTIARY, Font.BOLD);
        copyStepState = label("WAITING", 9, TERTIARY, Font.BOLD);

        chooseStepCard = workflowStep("1", "Choose your mod folder", "Pick the folder with your mod's files.", chooseStepState);
        checkStepCard = workflowStep("2", "Check the project", "See what needs attention before copying.", checkStepState);
        copyStepCard = workflowStep("3", "Create a Forge copy", "Your original project stays untouched.", copyStepState);

        installStepAction(chooseStepCard, this::browseProject, true,
                "Choose the folder where your mod's files are stored.");
        installStepAction(checkStepCard, this::analyzeProject, false,
                "Check your mod for changes needed for Forge.");
        installStepAction(copyStepCard, this::createMigration, false,
                "Create a separate Forge copy after the check is complete.");

        strip.add(chooseStepCard);
        strip.add(checkStepCard);
        strip.add(copyStepCard);
        updateWorkflowSteps();
        return strip;
    }

    private RoundedPanel workflowStep(String number, String title, String hint, JLabel state) {
        RoundedPanel card = new RoundedPanel(SURFACE_HIGH, BORDER, 20, new EmptyBorder(10, 12, 10, 12));
        card.setLayout(new BorderLayout(10, 0));

        RoundedPanel marker = new RoundedPanel(ORANGE_SOFT, BORDER, 15, new EmptyBorder(0, 0, 0, 0));
        marker.setLayout(new java.awt.GridBagLayout());
        marker.setPreferredSize(new Dimension(34, 34));
        marker.add(label(number, 14, ORANGE, Font.BOLD));
        card.add(marker, BorderLayout.WEST);

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        titleRow.add(label(title, 12, TEXT, Font.BOLD), BorderLayout.WEST);
        titleRow.add(state, BorderLayout.EAST);
        text.add(titleRow);
        text.add(Box.createVerticalStrut(4));
        text.add(label(hint, 10, SECONDARY, Font.PLAIN));
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    private void installStepAction(RoundedPanel card, Runnable action, boolean alwaysEnabled, String tooltip) {
        card.setToolTipText(tooltip);
        MouseAdapter click = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (!busy && (alwaysEnabled || card == checkStepCard && hasProjectFolder()
                        || card == copyStepCard && migrateButton.isEnabled())) {
                    action.run();
                }
            }
        };
        installStepListener(card, click);
    }

    private void installStepListener(Component component, MouseAdapter click) {
        component.addMouseListener(click);
        if (component instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) installStepListener(child, click);
        }
    }

    private void updateWorkflowSteps() {
        if (chooseStepCard == null) return;
        boolean hasFolder = hasProjectFolder();
        boolean checked = snapshot != null && lastPlan != null;
        boolean canCopy = checked && lastPlan.blockerCount() == 0;

        setWorkflowStep(chooseStepCard, chooseStepState,
                hasFolder ? "DONE" : "START HERE",
                hasFolder ? GREEN : ORANGE,
                hasFolder ? GREEN_SOFT : ORANGE_SOFT,
                hasFolder ? GREEN : ORANGE,
                !busy);
        setWorkflowStep(checkStepCard, checkStepState,
                checked ? "DONE" : hasFolder ? "NEXT" : "WAITING",
                checked ? GREEN : hasFolder ? ORANGE : TERTIARY,
                checked ? GREEN_SOFT : hasFolder ? ORANGE_SOFT : SURFACE_HIGH,
                checked ? GREEN : hasFolder ? ORANGE : TERTIARY,
                hasFolder && !busy);
        setWorkflowStep(copyStepCard, copyStepState,
                !checked ? "WAITING" : canCopy ? "READY" : "NEEDS FIXES",
                canCopy ? GREEN : checked ? RED : TERTIARY,
                canCopy ? GREEN_SOFT : checked ? RED_SOFT : SURFACE_HIGH,
                canCopy ? GREEN : checked ? RED : TERTIARY,
                canCopy && !busy);
    }

    private void setWorkflowStep(
            RoundedPanel card, JLabel state, String text, Color color, Color fill, Color stroke, boolean enabled
    ) {
        state.setText(text);
        state.setForeground(color);
        card.setAppearance(fill, enabled ? stroke : BORDER);
        java.awt.Cursor cursor = enabled
                ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
                : java.awt.Cursor.getDefaultCursor();
        setCursorRecursively(card, cursor);
    }

    private void setCursorRecursively(Component component, java.awt.Cursor cursor) {
        component.setCursor(cursor);
        if (component instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) setCursorRecursively(child, cursor);
        }
    }

    private boolean hasProjectFolder() {
        String value = projectPathField.getText().trim();
        if (value.isEmpty()) return false;
        try {
            return Files.isDirectory(Path.of(value));
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private JPanel metricCell(String title, JLabel value, Color valueColor) {
        JPanel cell = new JPanel();
        cell.setOpaque(false);
        cell.setLayout(new BoxLayout(cell, BoxLayout.Y_AXIS));
        cell.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER),
                new EmptyBorder(3, 18, 3, 18)
        ));
        value.setForeground(valueColor);
        cell.add(value);
        cell.add(Box.createVerticalStrut(2));
        cell.add(label(title, 9, TERTIARY, Font.BOLD));
        return cell;
    }

    private JComponent buildSegmentBar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setOpaque(false);
        RoundedPanel group = new RoundedPanel(SURFACE, BORDER, 24, new EmptyBorder(3, 3, 3, 3));
        group.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 3, 1));
        addNavigation(group, "Check", "findings");
        addNavigation(group, "Files", "files");
        addNavigation(group, "Changes", "rules");
        addNavigation(group, "Summary", "activity");
        bar.add(group, BorderLayout.WEST);
        analysisSummary.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        bar.add(analysisSummary, BorderLayout.EAST);
        return bar;
    }

    private JComponent buildStatusBar() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(SIDEBAR);
        footer.setPreferredSize(new Dimension(0, 31));
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
                new EmptyBorder(0, 28, 0, 28)
        ));
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        statusLabel.setForeground(SECONDARY);
        footer.add(statusLabel, BorderLayout.WEST);

        progressBar.setIndeterminate(true);
        progressBar.setPreferredSize(new Dimension(112, 7));
        progressBar.setBorderPainted(false);
        progressBar.setForeground(ORANGE);
        progressBar.setBackground(SURFACE_HIGH);
        progressBar.setVisible(false);
        footer.add(progressBar, BorderLayout.EAST);
        return footer;
    }

    private void addNavigation(JPanel group, String title, String page) {
        JButton button = new JButton(title);
        button.setHorizontalAlignment(SwingConstants.CENTER);
        button.setBorder(new EmptyBorder(8, 14, 8, 14));
        button.setBackground(SURFACE);
        button.setForeground(SECONDARY);
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setPreferredSize(new Dimension(Math.max(76, title.length() * 8 + 30), 34));
        button.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.addActionListener(event -> showPage(page));
        navigationButtons.add(button);
        group.add(button);
    }

    private void installPages() {
        pageHost.add(buildWorkspace(), "findings");
        pageHost.add(buildInventoryPage(), "files");
        pageHost.add(buildRules(), "rules");
        pageHost.add(buildActivity(), "activity");
    }

    private JComponent buildWorkspace() {
        JPanel listPanel = panelCard();
        listPanel.setLayout(new BorderLayout(0, 10));

        JPanel listHeader = new JPanel();
        listHeader.setOpaque(false);
        listHeader.setLayout(new BoxLayout(listHeader, BoxLayout.Y_AXIS));
        listHeader.add(label("What needs your attention?", 15, TEXT, Font.BOLD));
        listHeader.add(Box.createVerticalStrut(4));
        listHeader.add(label("Select an item to see what it means. Double-click its file to open it.", 10, SECONDARY, Font.PLAIN));

        JPanel headerRow = new JPanel(new BorderLayout(10, 0));
        headerRow.setOpaque(false);
        headerRow.add(listHeader, BorderLayout.WEST);
        findingsFilterField.setPreferredSize(new Dimension(220, 34));
        headerRow.add(findingsFilterField, BorderLayout.EAST);
        listPanel.add(headerRow, BorderLayout.NORTH);

        findingsTable = styleFindingsTable(new JTable(findingsModel));
        findingsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        findingsTable.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        findingsSorter = new TableRowSorter<>(findingsModel);
        findingsTable.setRowSorter(findingsSorter);
        installFilter(findingsFilterField, findingsSorter);
        findingsTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) updateFindingInspector(selectedFinding());
        });
        findingsTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && findingsTable.getSelectedRow() >= 0) openSelectedFindingFile();
            }
        });

        JScrollPane scroll = new JScrollPane(findingsTable);
        styleScrollPane(scroll);
        findingsContent.setOpaque(false);
        findingsContent.add(buildEmptyState(
                "YOUR FIRST STEP",
                "Start with your mod folder",
                "Choose the folder where your mod's files are stored. Then press “Check project” to see what needs to change.",
                "Choose mod folder",
                this::browseProject,
                ORANGE
        ), "start");
        findingsContent.add(buildEmptyState(
                "CHECK COMPLETE",
                "No known issues were found",
                "1N0F did not find anything this profile knows how to stop. This is not a build or gameplay compatibility test.",
                "View project files",
                () -> showPage("files"),
                GREEN
        ), "clear");
        findingsContent.add(scroll, "results");
        findingsContentLayout.show(findingsContent, "start");
        listPanel.add(findingsContent, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, listPanel, buildFindingInspector());
        split.setResizeWeight(0.64);
        split.setDividerSize(8);
        split.setBorder(null);
        split.setBackground(CANVAS);
        split.setContinuousLayout(true);
        return split;
    }

    private JComponent buildFindingInspector() {
        JPanel panel = panelCard();
        panel.setPreferredSize(new Dimension(340, 0));
        panel.setLayout(new BorderLayout(0, 12));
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
        JScrollPane detailScroll = new JScrollPane(details);
        styleScrollPane(detailScroll);
        panel.add(detailScroll, BorderLayout.CENTER);

        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        openFindingFileButton.setEnabled(false);
        copyFindingPathButton.setEnabled(false);
        openFindingFileButton.addActionListener(event -> openSelectedFindingFile());
        copyFindingPathButton.addActionListener(event -> copySelectedFindingPath());
        actions.add(openFindingFileButton);
        actions.add(copyFindingPathButton);
        panel.add(actions, BorderLayout.SOUTH);
        updateFindingInspector(null);
        return panel;
    }

    private JComponent buildInventoryPage() {
        JPanel listPanel = panelCard();
        listPanel.setLayout(new BorderLayout(0, 10));

        JPanel listHeader = new JPanel();
        listHeader.setOpaque(false);
        listHeader.setLayout(new BoxLayout(listHeader, BoxLayout.Y_AXIS));
        listHeader.add(label("Files in your mod", 15, TEXT, Font.BOLD));
        listHeader.add(Box.createVerticalStrut(4));
        listHeader.add(label("Choose a file for details. Double-click to open it.", 10, SECONDARY, Font.PLAIN));

        JPanel headerRow = new JPanel(new BorderLayout(10, 0));
        headerRow.setOpaque(false);
        headerRow.add(listHeader, BorderLayout.WEST);
        filesFilterField.setPreferredSize(new Dimension(240, 34));
        headerRow.add(filesFilterField, BorderLayout.EAST);
        listPanel.add(headerRow, BorderLayout.NORTH);

        inventoryTable = styleInventoryTable(new JTable(inventoryModel));
        inventoryTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        inventoryTable.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        inventorySorter = new TableRowSorter<>(inventoryModel);
        inventoryTable.setRowSorter(inventorySorter);
        installFilter(filesFilterField, inventorySorter);
        inventoryTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) updateFileInspector(selectedProjectFile());
        });
        inventoryTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && inventoryTable.getSelectedRow() >= 0) openSelectedProjectFile();
            }
        });

        JScrollPane scroll = new JScrollPane(inventoryTable);
        styleScrollPane(scroll);
        filesContent.setOpaque(false);
        filesContent.add(buildEmptyState(
                "AFTER THE CHECK",
                "Your project files will appear here",
                "Press “Check project” first. 1N0F will then list your source code, build files and resources.",
                "Check project",
                this::analyzeProject,
                ORANGE
        ), "start");
        filesContent.add(scroll, "results");
        filesContentLayout.show(filesContent, "start");
        listPanel.add(filesContent, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, listPanel, buildFileInspector());
        split.setResizeWeight(0.64);
        split.setDividerSize(8);
        split.setBorder(null);
        split.setBackground(CANVAS);
        split.setContinuousLayout(true);
        return split;
    }

    private JComponent buildFileInspector() {
        JPanel panel = panelCard();
        panel.setPreferredSize(new Dimension(340, 0));
        panel.setLayout(new BorderLayout(0, 12));
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(label("FILE DETAILS", 10, SECONDARY, Font.BOLD));
        heading.add(Box.createVerticalStrut(8));
        heading.add(fileTitleLabel);
        panel.add(heading, BorderLayout.NORTH);

        JScrollPane detailScroll = new JScrollPane(fileDetailArea);
        styleScrollPane(detailScroll);
        panel.add(detailScroll, BorderLayout.CENTER);

        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        openSelectedFileButton.setEnabled(false);
        copySelectedFilePathButton.setEnabled(false);
        openSelectedFileButton.addActionListener(event -> openSelectedProjectFile());
        copySelectedFilePathButton.addActionListener(event -> copySelectedProjectFilePath());
        actions.add(openSelectedFileButton);
        actions.add(copySelectedFilePathButton);
        panel.add(actions, BorderLayout.SOUTH);
        updateFileInspector(null);
        return panel;
    }

    private JComponent buildRules() {
        JSplitPane left = new JSplitPane(JSplitPane.VERTICAL_SPLIT, buildMappingsPanel(), buildGatesPanel());
        left.setResizeWeight(0.52);
        left.setDividerSize(7);
        left.setBorder(null);

        JSplitPane workspace = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, buildRuleInspector());
        workspace.setResizeWeight(0.63);
        workspace.setDividerSize(8);
        workspace.setBorder(null);
        workspace.setContinuousLayout(true);
        return workspace;
    }

    private JComponent buildEmptyState(
            String eyebrow, String title, String description, String actionText, Runnable action, Color accent
    ) {
        JPanel background = new JPanel(new GridBagLayout());
        background.setOpaque(false);

        RoundedPanel card = new RoundedPanel(SURFACE_HIGH, BORDER, 24, new EmptyBorder(24, 24, 24, 24));
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setPreferredSize(new Dimension(490, 290));
        card.setAlignmentX(Component.CENTER_ALIGNMENT);

        RoundedPanel symbol = new RoundedPanel(
                accent == GREEN ? GREEN_SOFT : ORANGE_SOFT,
                BORDER,
                22,
                new EmptyBorder(0, 0, 0, 0)
        );
        symbol.setLayout(new java.awt.GridBagLayout());
        symbol.setPreferredSize(new Dimension(52, 52));
        symbol.setMaximumSize(new Dimension(52, 52));
        symbol.setAlignmentX(Component.CENTER_ALIGNMENT);
        symbol.add(label("X", 24, accent, Font.BOLD));

        JLabel eyebrowLabel = label(eyebrow, 9, accent, Font.BOLD);
        eyebrowLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel titleLabel = label(title, 19, TEXT, Font.BOLD);
        titleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel descriptionLabel = new JLabel(
                "<html><div style='text-align:center;width:390px'>" + escapeHtml(description) + "</div></html>"
        );
        descriptionLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        descriptionLabel.setForeground(SECONDARY);
        descriptionLabel.setHorizontalAlignment(SwingConstants.CENTER);
        descriptionLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JButton actionButton = primaryButton(actionText);
        actionButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        actionButton.addActionListener(event -> action.run());

        card.add(symbol);
        card.add(Box.createVerticalStrut(15));
        card.add(eyebrowLabel);
        card.add(Box.createVerticalStrut(7));
        card.add(titleLabel);
        card.add(Box.createVerticalStrut(8));
        card.add(descriptionLabel);
        card.add(Box.createVerticalStrut(18));
        card.add(actionButton);
        background.add(card);
        return background;
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private JComponent buildMappingsPanel() {
        JPanel panel = panelCard();
        panel.setLayout(new BorderLayout(0, 8));
        panel.add(label("Changes 1N0F can make automatically", 14, TEXT, Font.BOLD), BorderLayout.NORTH);

        DefaultTableModel model = readOnlyModel("FROM", "TO", "TYPE");
        for (SymbolMapping mapping : profile.symbolMappings()) {
            model.addRow(new Object[]{mapping.source(), mapping.target(), mapping.classification()});
        }
        mappingsTable = styleTable(new JTable(model));
        mappingsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        mappingsTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) updateMappingInspector();
        });
        JScrollPane scroll = new JScrollPane(mappingsTable);
        styleScrollPane(scroll);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildGatesPanel() {
        JPanel panel = panelCard();
        panel.setLayout(new BorderLayout(0, 8));
        panel.add(label("Needs a developer's change", 14, TEXT, Font.BOLD), BorderLayout.NORTH);

        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        for (ManualGate gate : profile.manualGates()) {
            JButton item = secondaryButton(gate.title() + "    ·    Needs a fix");
            item.setHorizontalAlignment(SwingConstants.LEFT);
            item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            item.setAlignmentX(Component.LEFT_ALIGNMENT);
            item.addActionListener(event -> updateGateInspector(gate));
            list.add(item);
            list.add(Box.createVerticalStrut(6));
        }
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(null);
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildRuleInspector() {
        JPanel panel = panelCard();
        panel.setPreferredSize(new Dimension(340, 0));
        panel.setLayout(new BorderLayout(0, 12));
        panel.add(ruleTitleLabel, BorderLayout.NORTH);
        setDetailText(ruleDetailArea, "Choose a verified mapping or a manual-review item to see what it does, why it exists, and what work it requires.");
        JScrollPane scroll = new JScrollPane(ruleDetailArea);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private void updateMappingInspector() {
        if (mappingsTable == null || mappingsTable.getSelectedRow() < 0) return;
        int modelRow = mappingsTable.convertRowIndexToModel(mappingsTable.getSelectedRow());
        SymbolMapping mapping = profile.symbolMappings().get(modelRow);
        ruleTitleLabel.setText("Verified mapping");
        setDetailText(ruleDetailArea,
                "SOURCE\n" + mapping.source() + "\n\nTARGET\n" + mapping.target()
                + "\n\nWHAT THIS DOES\nThis exact source symbol is rewritten to the target symbol during migration."
                + "\n\nWHY IT IS SAFE\nThe mapping is narrow and deterministic. It does not rename similar text, comments, strings, or unrelated classes."
                + "\n\nWHEN IT IS USED\nAnalysis reports the mapping count, and the migration report records each changed file."
        );
    }

    private void updateGateInspector(ManualGate gate) {
        ruleTitleLabel.setText(gate.title());
        setDetailText(ruleDetailArea,
                "STATUS\nNeeds a developer's change\n\nWHY THIS EXISTS\n" + gate.explanation()
                + "\n\nAFFECTED APIs\n" + String.join("\n", gate.identifiers())
                + "\n\nNEXT STEP\nImplement and test a dedicated Forge-compatible conversion before treating this area as portable."
        );
    }

    private JComponent buildActivity() {
        JPanel page = panelCard();
        page.setLayout(new BorderLayout(0, 10));
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.add(label("Report", 14, TEXT, Font.BOLD), BorderLayout.WEST);
        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        copyReportButton.addActionListener(event -> copyReport());
        openReportButton.addActionListener(event -> openReportFile());
        copyReportButton.setEnabled(false);
        openReportButton.setEnabled(false);
        actions.add(copyReportButton);
        actions.add(openReportButton);
        heading.add(actions, BorderLayout.EAST);
        page.add(heading, BorderLayout.NORTH);

        activityArea.setEditable(false);
        activityArea.setLineWrap(true);
        activityArea.setWrapStyleWord(true);
        activityArea.setBackground(SURFACE);
        activityArea.setForeground(TEXT);
        activityArea.setFont(new Font("Consolas", Font.PLAIN, 12));
        activityArea.setBorder(new EmptyBorder(14, 15, 14, 15));
        activityArea.setText("No report yet. Run Analyze to create a report.");
        JScrollPane scroll = new JScrollPane(activityArea);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(SURFACE);
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    private void installFilter(JTextField field, TableRowSorter<DefaultTableModel> sorter) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            private void apply() {
                String query = field.getText().trim();
                sorter.setRowFilter(query.isEmpty() ? null : RowFilter.regexFilter("(?i)" + Pattern.quote(query)));
            }
            @Override public void insertUpdate(DocumentEvent event) { apply(); }
            @Override public void removeUpdate(DocumentEvent event) { apply(); }
            @Override public void changedUpdate(DocumentEvent event) { apply(); }
        });
    }

    private void updateFindingInspector(MigrationFinding finding) {
        boolean selected = finding != null;
        openFindingFileButton.setEnabled(selected && hasSourceFile(finding.relativePath()));
        copyFindingPathButton.setEnabled(selected && !finding.relativePath().isBlank());
        if (!selected) {
            findingStatusLabel.setText(lastPlan == null ? "WAITING FOR ANALYSIS" : "NO MATCHES");
            findingStatusLabel.setForeground(SECONDARY);
            boolean filtered = !findingsFilterField.getText().isBlank();
            findingTitleLabel.setText(lastPlan == null
                    ? "Choose your mod folder to begin"
                    : filtered ? "No matching findings" : "No known issues found");
            setDetailText(findingWhatArea, lastPlan == null
                    ? "Choose your mod folder and press Check project. 1N0F will inspect it on this computer."
                    : filtered
                    ? "No finding matches this search. Clear or change the search field to see the other results."
                    : "The current profile did not match any configured migration issues."
                            + "\n\nThis does not prove that the target build or gameplay behaviour is compatible.");
            setDetailText(findingWhyArea, "Analysis only checks transformations and incompatibilities that this profile knows about.");
            setDetailText(findingNextArea, lastPlan == null
                    ? "After analysis, select any result to see what it means and how to address it."
                    : filtered
                    ? "Clear the search to return to the full findings list."
                    : "Open Files to browse your mod, or Changes to see what 1N0F can update. Create a copy only when the check allows it.");
            return;
        }
        FindingExplanation explanation = explainFinding(finding);
        findingStatusLabel.setText(detailStatusText(finding.severity()));
        findingStatusLabel.setForeground(severityColor(statusText(finding.severity())));
        findingTitleLabel.setText(explanation.title());
        setDetailText(findingWhatArea, explanation.what());
        setDetailText(findingWhyArea, explanation.why());
        setDetailText(findingNextArea, explanation.nextStep());
    }

    private FindingExplanation explainFinding(MigrationFinding finding) {
        String location = finding.relativePath().isBlank() ? "Project-wide" : finding.relativePath();
        return switch (finding.code()) {
            case "UNKNOWN_SOURCE_IMPORT" -> new FindingExplanation(
                    "No verified Forge replacement",
                    "The file imports a NeoForge API that 1N0F does not yet have an exact, tested Forge mapping for."
                            + (finding.symbol().isBlank() ? "" : "\n\nAPI: " + finding.symbol()),
                    "A direct package rename may compile but still change event flow, lifecycle, or runtime behaviour. 1N0F stops here rather than guessing.",
                    "Review every use of this API in " + location
                            + ". Identify the Forge equivalent and its behavioural differences, then implement and test a dedicated migration rule."
            );
            case "MANUAL_GATE" -> {
                ManualGate match = profile.manualGates().stream()
                        .filter(gate -> gate.identifiers().stream().anyMatch(id ->
                                finding.message().contains(id) || finding.message().contains(gate.title())))
                        .findFirst().orElse(null);
                yield new FindingExplanation(
                        match == null ? "Manual conversion required" : match.title(),
                        match == null ? finding.message() : match.explanation(),
                        "This API family has no safe automatic conversion in the current profile.",
                        "Inspect the API usage in " + location + ", implement the equivalent Forge behaviour, and add a tested rule before migrating this project."
                );
            }
            case "NEOFORGE_METADATA" -> new FindingExplanation(
                    "Mod metadata uses NeoForge format",
                    "The project contains neoforge.mods.toml. Forge 1.20.1 expects Forge-specific mod metadata.",
                    "Without valid target metadata, Forge may not recognise the mod or its dependencies.",
                    "Create the corresponding META-INF/mods.toml for Forge and verify mod id, version, dependencies, and loader constraints."
            );
            case "NEOFORGE_GRADLE_PLUGIN" -> new FindingExplanation(
                    "Build configuration still targets NeoForge",
                    "A Gradle file references the NeoForge build plugin or NeoForge dependency coordinates.",
                    "The project cannot build against Forge 1.20.1 while this build configuration remains unchanged.",
                    "Convert the build configuration to the project's selected ForgeGradle version, Minecraft version, mappings, and dependencies."
            );
            case "JAVA_PARSE_ERROR" -> new FindingExplanation(
                    "Java source could not be analysed",
                    "The Java parser reported: " + finding.message(),
                    "1N0F cannot reliably inspect or rewrite a file it could not parse.",
                    "Open " + location + ", correct syntax issues or confirm the source language level, then run Analyze again."
            );
            case "KOTLIN_NOT_TRANSFORMED" -> new FindingExplanation(
                    "Kotlin source is not converted",
                    "This Kotlin file is inventoried, but this release of 1N0F has no Kotlin transformation engine.",
                    "The file will be copied unchanged and may still contain APIs unavailable in Forge.",
                    "Review the Kotlin implementation manually or convert required code through a dedicated, tested Kotlin rule."
            );
            case "RESOURCE_NOT_TRANSFORMED" -> new FindingExplanation(
                    "Resource is copied without conversion",
                    "This resource or configuration file is inventoried, but 1N0F does not yet validate or rewrite its schema.",
                    "A resource can be syntactically valid and still use loader-specific fields or paths.",
                    "Check the resource against Forge 1.20.1's expected format and validate it in the target client or server."
            );
            case "BUILD_CONFIGURATION_NOT_TRANSFORMED" -> new FindingExplanation(
                    "Build file has not been converted",
                    "1N0F found a Gradle build file but does not rewrite its configuration in this release.",
                    "A copied build file may still refer to source dependencies, plugins, or tasks that do not exist in ForgeGradle.",
                    "Review Gradle plugins, repositories, dependencies, mappings, and tasks for the target Forge environment."
            );
            case "JAVA_LANGUAGE_LEVEL_REVIEW" -> new FindingExplanation(
                    "Java language level is changing",
                    "The migration changes Java " + profile.javaSource() + " to Java " + profile.javaTarget()
                            + ". The current engine does not rewrite newer Java syntax.",
                    "Source code using syntax introduced after the target Java version may fail to compile.",
                    "Check source syntax and replace unsupported language features before building the migrated project."
            );
            default -> new FindingExplanation(
                    "Migration item needs attention",
                    finding.message(),
                    "The current migration profile cannot confirm that this part is safe to port automatically.",
                    "Review " + location + " and the reported API or resource, then rerun Analyze after making a verified change."
            );
        };
    }

    private MigrationFinding selectedFinding() {
        if (findingsTable == null || findingsTable.getSelectedRow() < 0) return null;
        int row = findingsTable.convertRowIndexToModel(findingsTable.getSelectedRow());
        return row >= 0 && row < displayedFindings.size() ? displayedFindings.get(row) : null;
    }

    private ProjectFile selectedProjectFile() {
        if (inventoryTable == null || inventoryTable.getSelectedRow() < 0) return null;
        int row = inventoryTable.convertRowIndexToModel(inventoryTable.getSelectedRow());
        return row >= 0 && row < displayedFiles.size() ? displayedFiles.get(row) : null;
    }

    private void updateFileInspector(ProjectFile file) {
        boolean selected = file != null;
        openSelectedFileButton.setEnabled(selected && hasSourceFile(file.relativePath()));
        copySelectedFilePathButton.setEnabled(selected);
        if (!selected) {
            fileTitleLabel.setText("Select a file");
            setDetailText(fileDetailArea, "Choose a file to see what kind of file it is, where it belongs in the project, and its size."
                    + "\n\nDouble-click a row to open that file with its associated desktop application.");
            return;
        }
        fileTitleLabel.setText(fileName(file.relativePath()));
        setDetailText(fileDetailArea,
                "TYPE\n" + file.kind() + " · " + fileKindDescription(file.kind())
                + "\n\nLOCATION\n" + file.relativePath()
                + "\n\nGRADLE MODULE\n" + file.module()
                + "\n\nSOURCE SET\n" + (file.sourceSet().isBlank() ? "Not detected" : file.sourceSet())
                + "\n\nSIZE\n" + humanSize(file.sizeBytes())
                + "\n\nSHA-256\n" + file.sha256()
        );
    }

    private static String fileKindDescription(dev.oneof.core.model.FileKind kind) {
        return switch (kind) {
            case JAVA -> "Java source";
            case KOTLIN -> "Kotlin source";
            case GRADLE -> "Gradle build configuration";
            case TOML -> "TOML metadata";
            case JSON -> "JSON data or configuration";
            case MIXIN_CONFIG -> "Mixin configuration";
            case ACCESS_TRANSFORMER -> "Access transformer";
            case TEXTURE -> "Texture or image";
            case NBT -> "NBT data";
            case RESOURCE -> "Game resource";
            case BINARY -> "Compiled or packed binary";
            case OTHER -> "Other project file";
        };
    }

    private static String fileName(String relativePath) {
        int separator = Math.max(relativePath.lastIndexOf('/'), relativePath.lastIndexOf('\\'));
        return separator < 0 ? relativePath : relativePath.substring(separator + 1);
    }

    private boolean hasSourceFile(String relativePath) {
        if (snapshot == null || relativePath == null || relativePath.isBlank()) return false;
        Path root = snapshot.root().toAbsolutePath().normalize();
        Path path = root.resolve(relativePath).normalize();
        return path.startsWith(root) && Files.isRegularFile(path);
    }

    private void openSelectedFindingFile() {
        MigrationFinding finding = selectedFinding();
        if (finding != null) openSourceFile(finding.relativePath());
    }

    private void openSelectedProjectFile() {
        ProjectFile file = selectedProjectFile();
        if (file != null) openSourceFile(file.relativePath());
    }

    private void openSourceFile(String relativePath) {
        if (!hasSourceFile(relativePath)) return;
        Path root = snapshot.root().toAbsolutePath().normalize();
        Path file = root.resolve(relativePath).normalize();
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                throw new IOException("This desktop environment cannot open files through its default application.");
            }
            Desktop.getDesktop().open(file.toFile());
            statusLabel.setText("OPENED  ·  " + fileName(relativePath));
        } catch (Exception exception) {
            showFailure("Could not open file", exception);
        }
    }

    private void copySelectedFindingPath() {
        MigrationFinding finding = selectedFinding();
        if (finding != null && !finding.relativePath().isBlank()) copySourcePath(finding.relativePath());
    }

    private void copySelectedProjectFilePath() {
        ProjectFile file = selectedProjectFile();
        if (file != null) copySourcePath(file.relativePath());
    }

    private void copySourcePath(String relativePath) {
        Path fullPath = snapshot.root().resolve(relativePath).normalize();
        if (!fullPath.startsWith(snapshot.root().normalize())) return;
        copyText(fullPath.toString(), "File path copied");
    }

    private void copyText(String value, String successMessage) {
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(value), null);
            statusLabel.setText(successMessage);
            statusLabel.setForeground(GREEN);
        } catch (Exception exception) {
            showFailure("Could not copy to clipboard", exception);
        }
    }

    private void copyReport() {
        if (!activityArea.getText().isBlank()) copyText(activityArea.getText(), "Report copied");
    }

    private void openReportFile() {
        if (lastReportPath == null || !Files.isRegularFile(lastReportPath)) return;
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                throw new IOException("This desktop environment cannot open files through its default application.");
            }
            Desktop.getDesktop().open(lastReportPath.toFile());
        } catch (Exception exception) {
            showFailure("Could not open report", exception);
        }
    }

    private void browseProject() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose the folder where your mod's files are stored");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setApproveButtonText("Use this folder");
        String current = projectPathField.getText().trim();
        if (!current.isEmpty()) {
            try {
                Path currentPath = Path.of(current);
                Path start = Files.isDirectory(currentPath) ? currentPath : currentPath.getParent();
                if (start != null && Files.isDirectory(start)) chooser.setCurrentDirectory(start.toFile());
            } catch (RuntimeException ignored) {
            }
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            projectPathField.setText(chooser.getSelectedFile().toPath().toString());
        }
    }

    private void analyzeProject() {
        Path project = selectedProject();
        if (project == null) return;
        setBusy(true, "SCANNING AND ANALYZING");
        analysisSummary.setText("Analyzing project…");

        new SwingWorker<AnalysisResult, Void>() {
            @Override
            protected AnalysisResult doInBackground() throws Exception {
                ProjectSnapshot scanned = scanner.scan(project);
                MigrationPlan plan = migrationService.plan(scanned, profile);
                return new AnalysisResult(scanned, plan);
            }

            @Override
            protected void done() {
                try {
                    AnalysisResult result = get();
                    snapshot = result.snapshot();
                    lastPlan = result.plan();
                    updateMetrics();
                    updateInventory();
                    updateFindings();
                    updateActivityForPlan(lastPlan);
                    analysisSummary.setText(summaryText(lastPlan));
                    statusLabel.setText(lastPlan.blockerCount() == 0
                            ? "Check complete. No known stopping issues were found."
                            : "Check complete. Some items need fixing before a copy can be created.");
                    statusLabel.setForeground(lastPlan.blockerCount() == 0 ? GREEN : RED);
                } catch (Exception exception) {
                    showFailure("Project analysis failed", exception);
                } finally {
                    setBusy(false, "");
                }
            }
        }.execute();
    }

    private void createMigration() {
        Path project = selectedProject();
        if (project == null) return;
        if (lastPlan == null || snapshot == null) {
            JOptionPane.showMessageDialog(
                    this,
                    "Analyze this project before creating a copy.",
                    "Analysis required",
                    JOptionPane.INFORMATION_MESSAGE
            );
            return;
        }
        if (lastPlan.blockerCount() > 0) {
            showPage("findings");
            statusLabel.setText("Copy not created. Open Check to see what needs fixing.");
            return;
        }

        Path defaultParent = project.getParent() == null ? project : project.getParent();
        JFileChooser chooser = new JFileChooser(defaultParent.toFile());
        chooser.setDialogTitle("Choose where to save the new Forge copy");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setApproveButtonText("Save copy here");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

        Path outputParent = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        Path output = outputParent.resolve(project.getFileName() + "-forge-copy");
        if (Files.exists(output)) {
            JOptionPane.showMessageDialog(
                    this,
                    "The destination already exists. Choose a new folder.",
                    "Destination exists",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        setBusy(true, "CREATING MIGRATED COPY");
        new SwingWorker<MigrationResult, Void>() {
            @Override
            protected MigrationResult doInBackground() throws Exception {
                return migrationService.migrate(project, output, profile, false);
            }

            @Override
            protected void done() {
                try {
                    MigrationResult result = get();
                    updateActivityForMigration(result);
                    statusLabel.setText("Forge copy created. It has not been built or tested in Minecraft yet.");
                    statusLabel.setForeground(GREEN);
                    showPage("activity");

                } catch (Exception exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    if (cause instanceof MigrationBlockedException blocked) {
                        lastPlan = blocked.plan();
                        updateFindings();
                        updateActivityForPlan(lastPlan);
                        analysisSummary.setText(summaryText(lastPlan));
                        updateActions();
                        showPage("findings");
                        statusLabel.setText("Copy not created. New items need attention.");
                        statusLabel.setForeground(RED);
                    } else {
                        showFailure("Could not create copy", exception);
                    }
                } finally {
                    setBusy(false, "");
                }
            }
        }.execute();
    }

    private Path selectedProject() {
        String value = projectPathField.getText().trim();
        if (value.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Choose a source project folder first.",
                    "Project required",
                    JOptionPane.WARNING_MESSAGE
            );
            return null;
        }
        Path project;
        try {
            project = Path.of(value).toAbsolutePath().normalize();
        } catch (RuntimeException exception) {
            showFailure("Invalid project path", exception);
            return null;
        }
        if (!Files.isDirectory(project)) {
            JOptionPane.showMessageDialog(
                    this,
                    "The selected path is not an existing directory.",
                    "Project folder not found",
                    JOptionPane.WARNING_MESSAGE
            );
            return null;
        }
        return project;
    }

    private void installProjectPathInvalidation() {
        projectPathField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                invalidateAnalysis();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                invalidateAnalysis();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                invalidateAnalysis();
            }
        });
    }

    private void invalidateAnalysis() {
        snapshot = null;
        lastPlan = null;
        fileValue.setText("—");
        moduleValue.setText("—");
        javaValue.setText("—");
        mappingValue.setText("—");
        metricsStrip.setVisible(false);
        inventoryModel.setRowCount(0);
        findingsModel.setRowCount(0);
        displayedFiles.clear();
        displayedFindings.clear();
        findingsContentLayout.show(findingsContent, "start");
        filesContentLayout.show(filesContent, "start");
        updateFindingInspector(null);
        updateFileInspector(null);
        lastReportPath = null;
        copyReportButton.setEnabled(false);
        openReportButton.setEnabled(false);
        findingsFilterField.setText("");
        filesFilterField.setText("");
        analysisSummary.setText("Not analysed");
        updateActions();
    }

    private void updateMetrics() {
        fileValue.setText(Integer.toString(snapshot.files().size()));
        moduleValue.setText(Integer.toString(snapshot.modules().size()));
        javaValue.setText(Long.toString(snapshot.javaFileCount()));
        mappingValue.setText(Integer.toString(lastPlan == null ? 0 : lastPlan.knownMappings()));
        metricsStrip.setVisible(true);
        metricsStrip.revalidate();
        metricsStrip.repaint();
    }

    private void updateInventory() {
        inventoryModel.setRowCount(0);
        displayedFiles.clear();
        if (snapshot == null) {
            filesContentLayout.show(filesContent, "start");
            updateFileInspector(null);
            return;
        }
        for (ProjectFile file : snapshot.files()) {
            displayedFiles.add(file);
            inventoryModel.addRow(new Object[]{
                    file.relativePath(), file.kind(), file.module(),
                    file.sourceSet().isBlank() ? "—" : file.sourceSet(), humanSize(file.sizeBytes())
            });
        }
        filesContentLayout.show(filesContent, displayedFiles.isEmpty() ? "start" : "results");
        updateFileInspector(null);
    }

    private void updateFindings() {
        findingsModel.setRowCount(0);
        displayedFindings.clear();
        if (lastPlan != null) {
            for (MigrationFinding finding : lastPlan.findings()) {
                displayedFindings.add(finding);
                findingsModel.addRow(new Object[]{
                        statusText(finding.severity()),
                        finding.relativePath().isBlank() ? "—" : finding.relativePath(),
                        findingTableSummary(finding)
                });
            }
        }
        if (lastPlan == null) {
            findingsContentLayout.show(findingsContent, "start");
        } else if (displayedFindings.isEmpty()) {
            findingsContentLayout.show(findingsContent, "clear");
        } else {
            findingsContentLayout.show(findingsContent, "results");
        }
        if (findingsTable != null && !displayedFindings.isEmpty()) {
            int selectedModelRow = 0;
            for (int index = 0; index < displayedFindings.size(); index++) {
                if (displayedFindings.get(index).severity() == MigrationFinding.Severity.BLOCKER) {
                    selectedModelRow = index;
                    break;
                }
            }
            int viewRow = findingsTable.convertRowIndexToView(selectedModelRow);
            if (viewRow >= 0) findingsTable.setRowSelectionInterval(viewRow, viewRow);
            else updateFindingInspector(null);
        } else {
            updateFindingInspector(null);
        }
    }

    private static String findingTableSummary(MigrationFinding finding) {
        return switch (finding.code()) {
            case "UNKNOWN_SOURCE_IMPORT" -> "NeoForge API has no verified Forge replacement";
            case "MANUAL_GATE" -> "Manual conversion is required";
            case "NEOFORGE_METADATA" -> "NeoForge metadata needs a Forge equivalent";
            case "NEOFORGE_GRADLE_PLUGIN" -> "Build setup still uses NeoForge";
            case "JAVA_PARSE_ERROR" -> "Java source could not be analysed";
            case "KOTLIN_NOT_TRANSFORMED" -> "Kotlin source is not converted";
            case "RESOURCE_NOT_TRANSFORMED" -> "Resource compatibility is unverified";
            case "BUILD_CONFIGURATION_NOT_TRANSFORMED" -> "Gradle configuration is copied unchanged";
            case "JAVA_LANGUAGE_LEVEL_REVIEW" -> "Java language level needs checking";
            default -> finding.message();
        };
    }

    private static String statusText(MigrationFinding.Severity severity) {
        return switch (severity) {
            case BLOCKER -> "Stops copy";
            case WARNING -> "Review";
            case INFO -> "Info";
        };
    }

    private static String detailStatusText(MigrationFinding.Severity severity) {
        return switch (severity) {
            case BLOCKER -> "Stops copy · must be resolved";
            case WARNING -> "Review · copy is still allowed";
            case INFO -> "Information · copy is still allowed";
        };
    }

    private void updateActivityForPlan(MigrationPlan plan) {
        StringBuilder report = new StringBuilder();
        report.append("PROJECT ANALYSIS\n");
        report.append("────────────────────────────────────────\n\n");
        report.append("PROFILE     ").append(plan.profileName()).append('\n');
        report.append("FILES       ").append(plan.scannedFiles()).append('\n');
        report.append("JAVA        ").append(plan.javaFiles()).append('\n');
        report.append("CANDIDATES  ").append(plan.candidateFiles()).append('\n');
        report.append("MAPPINGS    ").append(plan.knownMappings()).append('\n');
        report.append("ITEMS PREVENTING COPY  ").append(plan.blockerCount()).append('\n');
        report.append("ITEMS TO REVIEW        ").append(plan.warningCount()).append("\n\n");
        report.append("FINDINGS\n");
        report.append("────────────────────────────────────────\n\n");
        if (plan.findings().isEmpty()) {
            report.append("No issues matched the current migration profile. This is not proof of build or gameplay compatibility.\n");
        } else {
            for (MigrationFinding finding : plan.findings()) {
                report.append(statusText(finding.severity())).append("  ").append(findingTableSummary(finding)).append('\n');
                if (!finding.relativePath().isBlank()) {
                    report.append("  ").append(finding.relativePath()).append('\n');
                }
                report.append("  ").append(finding.message()).append('\n');
                if (!finding.symbol().isBlank()) {
                    report.append("  ").append(finding.symbol()).append('\n');
                }
                report.append('\n');
            }
        }
        report.append("\nA clean plan is not proof of build, runtime, or gameplay parity.");
        lastReportPath = null;
        copyReportButton.setEnabled(true);
        openReportButton.setEnabled(false);
        activityArea.setText(report.toString());
        activityArea.setCaretPosition(0);
    }

    private void updateActivityForMigration(MigrationResult result) {
        StringBuilder report = new StringBuilder();
        report.append("MIGRATION OUTPUT CREATED\n");
        report.append("────────────────────────────────────────\n\n");
        report.append("SOURCE      ").append(result.source()).append('\n');
        report.append("OUTPUT      ").append(result.output()).append('\n');
        report.append("PROFILE     ").append(result.profileId()).append('\n');
        report.append("CHANGED     ").append(result.transformations().size()).append(" file(s)\n");
        report.append("FINDINGS    ").append(result.findings().size()).append("\n\n");
        report.append("TRANSFORMED FILES\n");
        report.append("────────────────────────────────────────\n\n");
        if (result.transformations().isEmpty()) {
            report.append("No Java transformations were applied.\n");
        } else {
            result.transformations().forEach(change -> {
                report.append(change.relativePath()).append('\n');
                change.mappings().forEach(mapping -> report.append("  ").append(mapping).append('\n'));
                report.append('\n');
            });
        }
        report.append("REPORT      ").append(result.output().resolve("1N0F-MIGRATION-REPORT.md")).append("\n\n");
        report.append("Validation level: TRANSFORMED. Build, startup, and gameplay parity have not been validated.");
        lastReportPath = result.output().resolve("1N0F-MIGRATION-REPORT.md");
        copyReportButton.setEnabled(true);
        openReportButton.setEnabled(Files.isRegularFile(lastReportPath));
        activityArea.setText(report.toString());
        activityArea.setCaretPosition(0);
    }

    private static String summaryText(MigrationPlan plan) {
        long stops = plan.blockerCount();
        long review = plan.warningCount();
        if (stops > 0) return stops + " things must be fixed · " + review + " worth checking";
        if (review > 0) return "No known stopping issues · " + review + " worth checking";
        return plan.knownMappings() + " automatic changes · no configured issues found";
    }

    private void setBusy(boolean value, String message) {
        busy = value;
        if (!message.isBlank()) {
            statusLabel.setText(message);
        }
        progressBar.setVisible(value);
        if (value) statusLabel.setForeground(ORANGE);
        setCursor(value
                ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR)
                : java.awt.Cursor.getDefaultCursor());
        updateActions();
    }

    private void updateActions() {
        boolean hasPath = hasProjectFolder();
        analyzeButton.setEnabled(!busy && hasPath);
        browseButton.setEnabled(!busy);
        migrateButton.setEnabled(!busy && lastPlan != null && lastPlan.blockerCount() == 0);
        migrateButton.setToolTipText(lastPlan == null
                ? "Check your mod first"
                : lastPlan.blockerCount() > 0
                ? "Open Check to see what must be fixed before a copy can be created"
                : "Create a separate Forge copy. Your original folder will stay untouched.");
        updateWorkflowSteps();
    }

    private void showFailure(String title, Exception exception) {
        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
        String message = cause.getMessage() == null ? cause.toString() : cause.getMessage();
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
        statusLabel.setText("Could not finish that action. Your original project is unchanged.");
        statusLabel.setForeground(RED);
    }

    private void showPage(String page) {
        activePage = page;
        pageLayout.show(pageHost, page);
        for (int index = 0; index < navigationButtons.size(); index++) {
            JButton button = navigationButtons.get(index);
            boolean selected = navigationPages[index].equals(page);
            button.setBackground(selected ? ORANGE_SOFT : SURFACE);
            button.setForeground(selected ? ORANGE : SECONDARY);
            button.setBorder(new EmptyBorder(8, 14, 8, 14));
        }
    }

    private static JPanel pageHeading(String title, String subtitle) {
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(label(title, 27, TEXT, Font.BOLD));
        heading.add(Box.createVerticalStrut(5));
        heading.add(label(subtitle, 11, SECONDARY, Font.PLAIN));
        return heading;
    }

    private static JTextField searchField(String placeholder) {
        JTextField field = new JTextField();
        field.putClientProperty("JTextField.placeholderText", placeholder);
        field.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        field.setPreferredSize(new Dimension(220, 34));
        field.setOpaque(false);
        field.setBorder(BorderFactory.createCompoundBorder(
                new RoundedLineBorder(BORDER, 18, 1, 10),
                new EmptyBorder(0, 4, 0, 4)
        ));
        return field;
    }

    private static JTextArea detailArea() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setForeground(SECONDARY);
        area.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        area.setBorder(new EmptyBorder(0, 0, 0, 0));
        area.setFocusable(false);
        area.setColumns(30);
        area.setRows(3);
        return area;
    }

    private static void setDetailText(JTextArea area, String value) {
        area.setText(value);
        int rows = 1;
        for (String line : value.split("\\R", -1)) rows += Math.max(1, (line.length() + 39) / 40);
        area.setRows(Math.min(80, Math.max(3, rows)));
        area.revalidate();
        area.repaint();
    }

    private static JComponent detailSection(String title, JTextArea textArea) {
        JPanel section = new JPanel(new BorderLayout(0, 6));
        section.setOpaque(false);
        section.add(label(title, 10, TEXT, Font.BOLD), BorderLayout.NORTH);
        section.add(textArea, BorderLayout.CENTER);
        section.setAlignmentX(Component.LEFT_ALIGNMENT);
        return section;
    }



    private record FindingExplanation(String title, String what, String why, String nextStep) {
    }

    private static JPanel panelCard() {
        return new RoundedPanel(SURFACE, BORDER, 20, new EmptyBorder(17, 17, 17, 17));
    }

    private static JComponent sectionHeading(String title, String subtitle) {
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(label(title, 12, TEXT, Font.BOLD));
        heading.add(Box.createVerticalStrut(3));
        heading.add(label(subtitle, 10, SECONDARY, Font.PLAIN));
        return heading;
    }

    private static JPanel metricCard(String title, JLabel value, String detail) {
        JPanel card = panelCard();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.add(label(title, 9, SECONDARY, Font.BOLD));
        card.add(Box.createVerticalStrut(9));
        card.add(value);
        card.add(Box.createVerticalStrut(3));
        card.add(label(detail, 10, TERTIARY, Font.PLAIN));
        return card;
    }

    private static JLabel metricValue() {
        JLabel value = label("—", 25, TEXT, Font.BOLD);
        return value;
    }

    private static JLabel label(String text, int size, Color color, int weight) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("Segoe UI", weight, size));
        label.setForeground(color);
        return label;
    }

    private static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(ORANGE);
        button.setForeground(new Color(27, 20, 10));
        button.setBorder(new EmptyBorder(10, 16, 10, 16));
        button.setFocusPainted(false);
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return button;
    }

    private static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(SURFACE_HIGH);
        button.setForeground(TEXT);
        button.setBorder(new RoundedLineBorder(BORDER, 20, 9, 13));
        button.setFocusPainted(false);
        button.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return button;
    }

    private static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private static JTable styleTable(JTable table) {
        table.setRowHeight(38);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setForeground(TEXT);
        table.setBackground(SURFACE);
        table.setSelectionBackground(ORANGE_SOFT);
        table.setSelectionForeground(TEXT);
        table.setGridColor(BORDER);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setBackground(SURFACE_HIGH);
        table.getTableHeader().setForeground(SECONDARY);
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 10));
        table.getTableHeader().setPreferredSize(new Dimension(0, 34));
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer();
        renderer.setBorder(new EmptyBorder(0, 8, 0, 8));
        renderer.setForeground(TEXT);
        renderer.setBackground(SURFACE);
        table.setDefaultRenderer(Object.class, renderer);
        return table;
    }

    private static JTable styleFindingsTable(JTable table) {
        styleTable(table);
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                    JTable source, Object value, boolean selected, boolean focused, int row, int column
            ) {
                super.getTableCellRendererComponent(source, value, selected, focused, row, column);
                setBorder(new EmptyBorder(0, 10, 0, 10));
                if (selected) {
                    setBackground(ORANGE_SOFT);
                    setForeground(column == 0 ? severityColor(value) : TEXT);
                } else {
                    setBackground(SURFACE);
                    setForeground(column == 0 ? severityColor(value) : TEXT);
                }
                if (column == 0) setFont(getFont().deriveFont(Font.BOLD));
                return this;
            }
        };
        for (int column = 0; column < table.getColumnCount(); column++) {
            table.getColumnModel().getColumn(column).setCellRenderer(renderer);
        }
        return table;
    }

    private static JTable styleInventoryTable(JTable table) {
        styleTable(table);
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                    JTable source, Object value, boolean selected, boolean focused, int row, int column
            ) {
                super.getTableCellRendererComponent(source, value, selected, focused, row, column);
                setBorder(new EmptyBorder(0, 10, 0, 10));
                setBackground(selected ? ORANGE_SOFT : SURFACE);
                setForeground(column == 1 ? fileKindColor(value) : TEXT);
                return this;
            }
        };
        for (int column = 0; column < table.getColumnCount(); column++) {
            table.getColumnModel().getColumn(column).setCellRenderer(renderer);
        }
        return table;
    }

    private static Color severityColor(Object value) {
        String severity = String.valueOf(value).toUpperCase(java.util.Locale.ROOT);
        if (severity.contains("STOP") || severity.contains("ERROR")) return RED;
        if (severity.contains("REVIEW") || severity.contains("MANUAL")) return ORANGE;
        if (severity.contains("CLEAR") || severity.contains("OK") || severity.contains("READY")) return GREEN;
        return MINT;
    }

    private static Color fileKindColor(Object value) {
        String kind = String.valueOf(value).toUpperCase(java.util.Locale.ROOT);
        return switch (kind) {
            case "JAVA" -> ORANGE;
            case "KOTLIN" -> PINK;
            case "JSON" -> GREEN;
            case "TOML", "GRADLE" -> AMBER;
            case "TEXTURE", "RESOURCE" -> MINT;
            default -> SECONDARY;
        };
    }

    private static void styleScrollPane(JScrollPane scroll) {
        scroll.setOpaque(false);
        scroll.setBorder(new RoundedLineBorder(BORDER, 18, 1, 1));
        scroll.getViewport().setBackground(SURFACE);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private record AnalysisResult(ProjectSnapshot snapshot, MigrationPlan plan) {
    }

    private static final class RoundedLineBorder extends AbstractBorder {
        private final Color color;
        private final int radius;
        private final Insets insets;

        private RoundedLineBorder(Color color, int radius, int verticalInset, int horizontalInset) {
            this.color = color;
            this.radius = radius;
            this.insets = new Insets(verticalInset, horizontalInset, verticalInset, horizontalInset);
        }

        @Override
        public void paintBorder(Component component, Graphics graphics, int x, int y, int width, int height) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(color);
            g.draw(new RoundRectangle2D.Float(
                    x + 0.5f, y + 0.5f, width - 1.0f, height - 1.0f, radius, radius
            ));
            g.dispose();
        }

        @Override
        public Insets getBorderInsets(Component component) {
            return new Insets(insets.top, insets.left, insets.bottom, insets.right);
        }

        @Override
        public Insets getBorderInsets(Component component, Insets target) {
            target.set(insets.top, insets.left, insets.bottom, insets.right);
            return target;
        }
    }

    private static final class RoundedPanel extends JPanel {
        private Color fill;
        private Color stroke;
        private final int radius;

        private RoundedPanel(Color fill, Color stroke, int radius, EmptyBorder inset) {
            this.fill = fill;
            this.stroke = stroke;
            this.radius = radius;
            setOpaque(false);
            setBorder(inset);
        }

        private void setAppearance(Color nextFill, Color nextStroke) {
            fill = nextFill;
            stroke = nextStroke;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int width = getWidth() - 1;
            int height = getHeight() - 1;
            g.setColor(fill);
            g.fillRoundRect(0, 0, width, height, radius, radius);
            g.setColor(stroke);
            g.drawRoundRect(0, 0, width, height, radius, radius);
            g.dispose();
        }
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
            g.fill(new RoundRectangle2D.Float(0.5f, 0.5f, 39, 39, 12, 12));
            g.setColor(BORDER);
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, 39, 39, 12, 12));

            Color[] colors = {
                    new Color(204, 120, 50),
                    new Color(187, 181, 41),
                    new Color(106, 135, 89),
                    new Color(104, 151, 187)
            };
            float[] stops = {0.0f, 0.34f, 0.68f, 1.0f};
            g.setPaint(new LinearGradientPaint(7, 8, 33, 32, stops, colors));
            g.setStroke(new java.awt.BasicStroke(5.2f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));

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
