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
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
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

public final class StudioApplication extends JFrame {
    private static final Color CANVAS = new Color(12, 12, 13);
    private static final Color SIDEBAR = new Color(16, 16, 17);
    private static final Color SURFACE = new Color(24, 24, 26);
    private static final Color SURFACE_HIGH = new Color(34, 34, 36);
    private static final Color BORDER = new Color(48, 48, 51);
    private static final Color TEXT = new Color(244, 244, 245);
    private static final Color SECONDARY = new Color(167, 167, 171);
    private static final Color TERTIARY = new Color(119, 119, 124);
    private static final Color GREEN = new Color(133, 196, 145);
    private static final Color AMBER = new Color(222, 176, 105);
    private static final Color RED = new Color(220, 119, 119);

    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pageHost = new JPanel(pageLayout);
    private final JTextField projectPathField = new JTextField();
    private final JLabel statusLabel = new JLabel("READY");
    private final JLabel fileValue = metricValue();
    private final JLabel moduleValue = metricValue();
    private final JLabel javaValue = metricValue();
    private final JLabel analysisSummary = label("Choose a project to begin.", 11, SECONDARY, Font.PLAIN);

    private final JButton browseButton = secondaryButton("Choose folder");
    private final JButton analyzeButton = primaryButton("Scan project");
    private final JButton migrateButton = secondaryButton("Create migrated copy");

    private final DefaultTableModel inventoryModel = readOnlyModel(
            "FILE", "TYPE", "MODULE", "SOURCE SET", "SIZE"
    );
    private final DefaultTableModel findingsModel = readOnlyModel(
            "LEVEL", "FILE", "DETAIL"
    );
    private final JTextArea activityArea = new JTextArea();

    private final ProjectScanner scanner = new ProjectScanner();
    private final ProjectMigrationService migrationService = new ProjectMigrationService();
    private final List<JButton> navigationButtons = new ArrayList<>();
    private final String[] navigationPages = {"workspace", "rules", "activity"};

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
        add(buildSidebar(), BorderLayout.WEST);
        add(buildMainArea(), BorderLayout.CENTER);
        installPages();
        showPage("workspace");
        installProjectPathInvalidation();
        updateActions();
    }

    private static void configureTheme() {
        UIManager.put("Panel.background", CANVAS);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("TextField.background", SURFACE_HIGH);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", TEXT);
        UIManager.put("TextField.selectionBackground", new Color(83, 83, 88));
        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.selectionBackground", new Color(61, 61, 65));
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Table.gridColor", BORDER);
        UIManager.put("ScrollPane.background", CANVAS);
        UIManager.put("Component.arc", 12);
        UIManager.put("Button.arc", 10);
        UIManager.put("TextComponent.arc", 9);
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

    private JComponent buildSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setBackground(SIDEBAR);
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER));
        sidebar.setPreferredSize(new Dimension(212, 0));
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));

        JPanel brand = new JPanel(new BorderLayout(11, 0));
        brand.setOpaque(false);
        brand.setBorder(new EmptyBorder(25, 18, 28, 14));
        LogoMark mark = new LogoMark();
        mark.setPreferredSize(new Dimension(40, 40));
        brand.add(mark, BorderLayout.WEST);

        JPanel wordmark = new JPanel();
        wordmark.setOpaque(false);
        wordmark.setLayout(new BoxLayout(wordmark, BoxLayout.Y_AXIS));
        wordmark.add(label("1N0F", 21, TEXT, Font.BOLD));
        wordmark.add(Box.createVerticalStrut(3));
        wordmark.add(label("MIGRATION STUDIO", 9, SECONDARY, Font.BOLD));
        brand.add(wordmark, BorderLayout.CENTER);
        sidebar.add(brand);

        sidebar.add(label("WORKSPACE", 9, TERTIARY, Font.BOLD));
        sidebar.add(Box.createVerticalStrut(10));
        addNavigation(sidebar, "Project", "workspace");
        addNavigation(sidebar, "Rules", "rules");
        addNavigation(sidebar, "Activity", "activity");
        sidebar.add(Box.createVerticalGlue());

        JPanel footer = new JPanel();
        footer.setOpaque(false);
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        footer.setBorder(new EmptyBorder(14, 18, 18, 14));
        JLabel local = label("LOCAL ONLY", 9, SECONDARY, Font.BOLD);
        footer.add(local);
        footer.add(Box.createVerticalStrut(5));
        footer.add(label("1N0F  ·  0.1.0", 10, TERTIARY, Font.PLAIN));
        sidebar.add(new javax.swing.JSeparator());
        sidebar.add(footer);
        return sidebar;
    }

    private void addNavigation(JPanel sidebar, String title, String page) {
        JButton button = new JButton(title);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setBorder(new EmptyBorder(11, 13, 11, 12));
        button.setBackground(SIDEBAR);
        button.setForeground(SECONDARY);
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        button.addActionListener(event -> showPage(page));
        navigationButtons.add(button);
        sidebar.add(button);
        sidebar.add(Box.createVerticalStrut(3));
    }

    private JComponent buildMainArea() {
        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(CANVAS);
        main.add(buildTopBar(), BorderLayout.NORTH);
        pageHost.setBackground(CANVAS);
        pageHost.setBorder(new EmptyBorder(18, 26, 18, 26));
        main.add(pageHost, BorderLayout.CENTER);
        main.add(buildStatusBar(), BorderLayout.SOUTH);
        return main;
    }

    private JComponent buildTopBar() {
        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(CANVAS);
        top.setBorder(new EmptyBorder(18, 27, 11, 27));
        top.add(label("MINECRAFT PROJECT MIGRATION", 9, TERTIARY, Font.BOLD), BorderLayout.WEST);
        top.add(label(
                profile.source().minecraft() + "  →  " + profile.target().minecraft(),
                10, SECONDARY, Font.PLAIN
        ), BorderLayout.EAST);
        return top;
    }

    private JComponent buildStatusBar() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(SIDEBAR);
        footer.setPreferredSize(new Dimension(0, 34));
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
                new EmptyBorder(0, 16, 0, 16)
        ));
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 9));
        statusLabel.setForeground(SECONDARY);
        footer.add(statusLabel, BorderLayout.WEST);
        footer.add(label("PROFILE  ·  " + profile.id(), 9, TERTIARY, Font.PLAIN), BorderLayout.EAST);
        return footer;
    }

    private void installPages() {
        pageHost.add(buildWorkspace(), "workspace");
        pageHost.add(buildRules(), "rules");
        pageHost.add(buildActivity(), "activity");
    }

    private JComponent buildWorkspace() {
        JPanel page = new JPanel(new BorderLayout(0, 14));
        page.setOpaque(false);
        page.add(pageHeading(
                "Project",
                "Inspect a source project and prepare a conservative migration."
        ), BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(buildProjectCard());
        body.add(Box.createVerticalStrut(13));

        JPanel metrics = new JPanel(new java.awt.GridLayout(1, 3, 11, 0));
        metrics.setOpaque(false);
        metrics.add(metricCard("FILES", fileValue, "Inventoried"));
        metrics.add(metricCard("MODULES", moduleValue, "Detected"));
        metrics.add(metricCard("JAVA SOURCES", javaValue, "Found in project"));
        body.add(metrics);
        body.add(Box.createVerticalStrut(13));

        JSplitPane details = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                buildInventoryPanel(),
                buildFindingsPanel()
        );
        details.setResizeWeight(0.63);
        details.setDividerSize(7);
        details.setBorder(null);
        details.setOpaque(false);
        details.setContinuousLayout(true);
        details.setMinimumSize(new Dimension(650, 300));
        details.setPreferredSize(new Dimension(1000, 360));
        body.add(details);

        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    private JComponent buildProjectCard() {
        JPanel card = panelCard();
        card.setLayout(new BorderLayout(0, 13));

        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.add(label("SOURCE FOLDER", 9, SECONDARY, Font.BOLD), BorderLayout.WEST);
        heading.add(label("READ ONLY", 9, TERTIARY, Font.BOLD), BorderLayout.EAST);
        card.add(heading, BorderLayout.NORTH);

        JPanel pathRow = new JPanel(new BorderLayout(9, 0));
        pathRow.setOpaque(false);
        projectPathField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        projectPathField.setPreferredSize(new Dimension(300, 39));
        projectPathField.setToolTipText("Path to the root directory of the source mod");
        pathRow.add(projectPathField, BorderLayout.CENTER);
        browseButton.addActionListener(event -> browseProject());
        pathRow.add(browseButton, BorderLayout.EAST);

        JPanel actions = new JPanel(new BorderLayout(12, 0));
        actions.setOpaque(false);
        JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        buttons.setOpaque(false);
        analyzeButton.addActionListener(event -> analyzeProject());
        migrateButton.addActionListener(event -> createMigration());
        buttons.add(analyzeButton);
        buttons.add(migrateButton);
        actions.add(buttons, BorderLayout.WEST);
        actions.add(analysisSummary, BorderLayout.CENTER);

        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(false);
        center.add(pathRow, BorderLayout.NORTH);
        center.add(actions, BorderLayout.SOUTH);
        card.add(center, BorderLayout.CENTER);
        return card;
    }

    private JComponent buildInventoryPanel() {
        JPanel panel = panelCard();
        panel.setLayout(new BorderLayout(0, 10));
        panel.add(sectionHeading("Inventory", "Files found in the scan boundary"), BorderLayout.NORTH);

        JTable table = styleTable(new JTable(inventoryModel));
        JScrollPane scroll = new JScrollPane(table);
        styleScrollPane(scroll);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildFindingsPanel() {
        JPanel panel = panelCard();
        panel.setLayout(new BorderLayout(0, 10));
        panel.add(sectionHeading("Findings", "Blockers and items requiring review"), BorderLayout.NORTH);

        JTable table = styleTable(new JTable(findingsModel));
        JScrollPane scroll = new JScrollPane(table);
        styleScrollPane(scroll);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildRules() {
        JPanel page = new JPanel(new BorderLayout(0, 15));
        page.setOpaque(false);
        page.add(pageHeading(
                "Rules",
                "The selected profile contains a small set of exact mappings and explicit manual gates."
        ), BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(buildMappingsPanel());
        body.add(Box.createVerticalStrut(13));
        body.add(buildGatesPanel());

        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    private JComponent buildMappingsPanel() {
        JPanel panel = panelCard();
        panel.setLayout(new BorderLayout(0, 10));
        panel.add(sectionHeading(
                "Exact symbol mappings",
                profile.symbolMappings().size() + " known source-to-target mappings"
        ), BorderLayout.NORTH);

        DefaultTableModel model = readOnlyModel("SOURCE", "TARGET", "CLASS");
        for (SymbolMapping mapping : profile.symbolMappings()) {
            model.addRow(new Object[]{
                    mapping.source(),
                    mapping.target(),
                    mapping.classification()
            });
        }
        JTable table = styleTable(new JTable(model));
        table.setPreferredScrollableViewportSize(new Dimension(760, Math.max(125, table.getRowHeight() * Math.min(8, model.getRowCount()))));
        JScrollPane scroll = new JScrollPane(table);
        styleScrollPane(scroll);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildGatesPanel() {
        JPanel panel = panelCard();
        panel.setLayout(new BorderLayout(0, 10));
        panel.add(sectionHeading(
                "Manual gates",
                "These APIs require semantic work and block strict migration when detected."
        ), BorderLayout.NORTH);

        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        for (ManualGate gate : profile.manualGates()) {
            JPanel item = new RoundedPanel(
                    SURFACE_HIGH, BORDER, 11, new EmptyBorder(12, 13, 12, 13)
            );
            item.setLayout(new BorderLayout(8, 5));
            JLabel title = label(gate.title(), 12, TEXT, Font.BOLD);
            JLabel classification = label(gate.classification(), 9, AMBER, Font.BOLD);
            JPanel titleRow = new JPanel(new BorderLayout());
            titleRow.setOpaque(false);
            titleRow.add(title, BorderLayout.WEST);
            titleRow.add(classification, BorderLayout.EAST);
            JTextArea explanation = new JTextArea(gate.explanation());
            explanation.setEditable(false);
            explanation.setLineWrap(true);
            explanation.setWrapStyleWord(true);
            explanation.setOpaque(false);
            explanation.setForeground(SECONDARY);
            explanation.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            explanation.setBorder(null);
            JLabel identifiers = label(String.join("  ·  ", gate.identifiers()), 10, TERTIARY, Font.PLAIN);
            item.add(titleRow, BorderLayout.NORTH);
            item.add(explanation, BorderLayout.CENTER);
            item.add(identifiers, BorderLayout.SOUTH);
            item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 118));
            list.add(item);
            list.add(Box.createVerticalStrut(8));
        }
        panel.add(list, BorderLayout.CENTER);
        return panel;
    }

    private JComponent buildActivity() {
        JPanel page = new JPanel(new BorderLayout(0, 14));
        page.setOpaque(false);
        page.add(pageHeading(
                "Activity",
                "The latest scan, plan, or migration result. Full migration details are also written to disk."
        ), BorderLayout.NORTH);

        JPanel panel = panelCard();
        panel.setLayout(new BorderLayout());
        activityArea.setEditable(false);
        activityArea.setLineWrap(true);
        activityArea.setWrapStyleWord(true);
        activityArea.setBackground(SURFACE);
        activityArea.setForeground(TEXT);
        activityArea.setFont(new Font("Consolas", Font.PLAIN, 12));
        activityArea.setBorder(new EmptyBorder(17, 17, 17, 17));
        activityArea.setText("No activity yet.\n\nChoose a project and run Scan project.");
        JScrollPane scroll = new JScrollPane(activityArea);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(SURFACE);
        panel.add(scroll, BorderLayout.CENTER);
        page.add(panel, BorderLayout.CENTER);
        return page;
    }

    private void browseProject() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose source project");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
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
                            ? "ANALYSIS COMPLETE  ·  STRICT MIGRATION AVAILABLE"
                            : "ANALYSIS COMPLETE  ·  BLOCKERS FOUND");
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
                    "Scan and analyze the project before creating a migrated copy.",
                    "Analysis required",
                    JOptionPane.INFORMATION_MESSAGE
            );
            return;
        }
        if (lastPlan.blockerCount() > 0) {
            showPage("activity");
            JOptionPane.showMessageDialog(
                    this,
                    "Strict migration is blocked by " + lastPlan.blockerCount()
                            + " finding(s). Review the findings before continuing.",
                    "Migration blocked",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        Path parent = project.getParent();
        String defaultOutput = (parent == null ? project : parent)
                .resolve(project.getFileName() + "-1n0f-output").toString();
        String target = JOptionPane.showInputDialog(
                this,
                "A separate output folder will be created. The source will remain unchanged.",
                defaultOutput
        );
        if (target == null || target.isBlank()) return;

        Path output;
        try {
            output = Path.of(target.trim());
        } catch (RuntimeException exception) {
            showFailure("Invalid output path", exception);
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
                    statusLabel.setText("TRANSFORMED  ·  BUILD AND RUNTIME VALIDATION NOT IMPLIED");
                    showPage("activity");
                    JOptionPane.showMessageDialog(
                            StudioApplication.this,
                            "A separate output copy was created. The source project was not modified.",
                            "Migration output created",
                            JOptionPane.INFORMATION_MESSAGE
                    );
                } catch (Exception exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    if (cause instanceof MigrationBlockedException blocked) {
                        lastPlan = blocked.plan();
                        updateFindings();
                        updateActivityForPlan(lastPlan);
                        analysisSummary.setText(summaryText(lastPlan));
                    }
                    showFailure("Strict migration did not create output", exception);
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
        inventoryModel.setRowCount(0);
        findingsModel.setRowCount(0);
        analysisSummary.setText("Project changed. Scan it again.");
        updateActions();
    }

    private void updateMetrics() {
        fileValue.setText(Integer.toString(snapshot.files().size()));
        moduleValue.setText(Integer.toString(snapshot.modules().size()));
        javaValue.setText(Long.toString(snapshot.javaFileCount()));
    }

    private void updateInventory() {
        inventoryModel.setRowCount(0);
        if (snapshot == null) return;
        for (ProjectFile file : snapshot.files()) {
            inventoryModel.addRow(new Object[]{
                    file.relativePath(),
                    file.kind(),
                    file.module(),
                    file.sourceSet().isBlank() ? "—" : file.sourceSet(),
                    humanSize(file.sizeBytes())
            });
        }
    }

    private void updateFindings() {
        findingsModel.setRowCount(0);
        if (lastPlan == null) return;
        for (MigrationFinding finding : lastPlan.findings()) {
            String location = finding.relativePath().isBlank() ? "—" : finding.relativePath();
            String detail = finding.message();
            if (!finding.symbol().isBlank()) {
                detail += "  [" + finding.symbol() + "]";
            }
            findingsModel.addRow(new Object[]{
                    finding.severity(),
                    location,
                    detail
            });
        }
        if (findingsModel.getRowCount() == 0) {
            findingsModel.addRow(new Object[]{"OK", "—", "No configured blockers or warnings were found."});
        }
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
        report.append("BLOCKERS    ").append(plan.blockerCount()).append('\n');
        report.append("WARNINGS    ").append(plan.warningCount()).append("\n\n");
        report.append("FINDINGS\n");
        report.append("────────────────────────────────────────\n\n");
        if (plan.findings().isEmpty()) {
            report.append("No configured blockers or warnings were found.\n");
        } else {
            for (MigrationFinding finding : plan.findings()) {
                report.append(finding.severity()).append("  ").append(finding.code()).append('\n');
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
        activityArea.setText(report.toString());
        activityArea.setCaretPosition(0);
    }

    private static String summaryText(MigrationPlan plan) {
        if (plan.blockerCount() > 0) {
            return plan.blockerCount() + " blockers · " + plan.warningCount() + " warnings";
        }
        return plan.knownMappings() + " exact mappings · " + plan.warningCount() + " warnings";
    }

    private void setBusy(boolean value, String message) {
        busy = value;
        if (!message.isBlank()) {
            statusLabel.setText(message);
        } else if (!value) {
            statusLabel.setText(lastPlan == null ? "READY" : "ANALYSIS COMPLETE");
        }
        setCursor(value
                ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR)
                : java.awt.Cursor.getDefaultCursor());
        updateActions();
    }

    private void updateActions() {
        boolean hasPath = !projectPathField.getText().isBlank();
        analyzeButton.setEnabled(!busy && hasPath);
        browseButton.setEnabled(!busy);
        migrateButton.setEnabled(!busy && lastPlan != null && lastPlan.blockerCount() == 0);
        migrateButton.setToolTipText(lastPlan == null
                ? "Run a project scan first"
                : lastPlan.blockerCount() > 0
                ? "Resolve migration blockers before creating output"
                : "Create a new transformed copy");
    }

    private void showFailure(String title, Exception exception) {
        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
        String message = cause.getMessage() == null ? cause.toString() : cause.getMessage();
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
        statusLabel.setText("ACTION FAILED  ·  SOURCE PROJECT UNCHANGED");
    }

    private void showPage(String page) {
        activePage = page;
        pageLayout.show(pageHost, page);
        for (int index = 0; index < navigationButtons.size(); index++) {
            JButton button = navigationButtons.get(index);
            boolean selected = navigationPages[index].equals(page);
            button.setBackground(selected ? SURFACE_HIGH : SIDEBAR);
            button.setForeground(selected ? TEXT : SECONDARY);
            button.setBorder(selected
                    ? BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(BORDER),
                            new EmptyBorder(10, 12, 10, 11)
                    )
                    : new EmptyBorder(11, 13, 11, 12));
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

    private static JPanel panelCard() {
        return new RoundedPanel(SURFACE, BORDER, 14, new EmptyBorder(15, 15, 15, 15));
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
        button.setBackground(new Color(236, 236, 238));
        button.setForeground(new Color(24, 24, 25));
        button.setBorder(new EmptyBorder(10, 15, 10, 15));
        button.setFocusPainted(false);
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        return button;
    }

    private static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(SURFACE_HIGH);
        button.setForeground(TEXT);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                new EmptyBorder(9, 13, 9, 13)
        ));
        button.setFocusPainted(false);
        button.setFont(new Font("Segoe UI", Font.BOLD, 11));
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
        table.setRowHeight(31);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        table.setForeground(TEXT);
        table.setBackground(SURFACE);
        table.setSelectionBackground(new Color(61, 61, 65));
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
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 9));
        table.getTableHeader().setPreferredSize(new Dimension(0, 31));
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer();
        renderer.setBorder(new EmptyBorder(0, 8, 0, 8));
        renderer.setForeground(TEXT);
        renderer.setBackground(SURFACE);
        table.setDefaultRenderer(Object.class, renderer);
        return table;
    }

    private static void styleScrollPane(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        scroll.getViewport().setBackground(SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private record AnalysisResult(ProjectSnapshot snapshot, MigrationPlan plan) {
    }

    private static final class RoundedPanel extends JPanel {
        private final Color fill;
        private final Color stroke;
        private final int radius;

        private RoundedPanel(Color fill, Color stroke, int radius, EmptyBorder inset) {
            this.fill = fill;
            this.stroke = stroke;
            this.radius = radius;
            setOpaque(false);
            setBorder(inset);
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
