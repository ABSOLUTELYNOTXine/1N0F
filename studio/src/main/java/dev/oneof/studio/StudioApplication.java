package dev.oneof.studio;

import com.formdev.flatlaf.FlatDarkLaf;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationPlan;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.ProfileLoader;
import dev.oneof.core.model.ProjectFile;
import dev.oneof.core.model.ProjectSnapshot;
import dev.oneof.migrator.MigrationBlockedException;
import dev.oneof.migrator.ProjectMigrationService;
import dev.oneof.scanner.ProjectScanner;

import javax.imageio.ImageIO;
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
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

public final class StudioApplication extends JFrame {
    private static final Color ONYX = new Color(0, 0, 0);
    private static final Color SIDEBAR = new Color(5, 5, 8);
    private static final Color PANEL = new Color(11, 12, 17);
    private static final Color PANEL_HIGH = new Color(19, 20, 28);
    private static final Color BORDER = new Color(43, 46, 58);
    private static final Color TEXT = new Color(246, 248, 252);
    private static final Color MUTED = new Color(161, 170, 188);
    private static final Color CYAN = new Color(53, 216, 242);
    private static final Color BLUE = new Color(91, 145, 255);
    private static final Color PURPLE = new Color(173, 119, 255);
    private static final Color GREEN = new Color(113, 226, 157);
    private static final Color AMBER = new Color(255, 190, 89);
    private static final Color RED = new Color(255, 94, 119);

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel content = new JPanel(cardLayout);
    private final JTextField projectPathField = new JTextField();
    private final JLabel statusLabel = new JLabel("LOCAL WORKSPACE  •  READY");
    private final JLabel fileMetric = new JLabel("—");
    private final JLabel moduleMetric = new JLabel("—");
    private final JLabel javaMetric = new JLabel("—");
    private final JLabel issueMetric = new JLabel("—");
    private final DefaultTableModel inventoryModel = new DefaultTableModel(
            new Object[]{"FILE", "TYPE", "MODULE", "SOURCE SET", "SIZE", "SHA-256"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    private final ProjectScanner scanner = new ProjectScanner();
    private final ProjectMigrationService migrationService = new ProjectMigrationService();
    private MigrationProfile profile;
    private ProjectSnapshot snapshot;
    private MigrationPlan lastPlan;
    private String activePage = "overview";

    public static void main(String[] args) {
        FlatDarkLaf.setup();
        configureTheme();
        javax.swing.SwingUtilities.invokeLater(() -> new StudioApplication().setVisible(true));
    }

    public StudioApplication() {
        super("1N0F Studio");
        profile = loadProfile();
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1120, 760));
        setSize(1480, 940);
        setLocationRelativeTo(null);
        setBackground(ONYX);
        setLayout(new BorderLayout());
        add(buildSidebar(), BorderLayout.WEST);
        add(buildWorkspace(), BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);
        installPages();
        showPage("overview");
    }

    private static void configureTheme() {
        UIManager.put("Panel.background", ONYX);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("TextField.background", PANEL_HIGH);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", CYAN);
        UIManager.put("TextField.selectionBackground", new Color(26, 64, 100));
        UIManager.put("Table.background", PANEL);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.selectionBackground", new Color(19, 67, 91));
        UIManager.put("Table.selectionForeground", Color.WHITE);
        UIManager.put("Table.gridColor", BORDER);
        UIManager.put("ScrollPane.background", ONYX);
        UIManager.put("Component.arc", 8);
        UIManager.put("Button.arc", 8);
        UIManager.put("TextComponent.arc", 6);
        UIManager.put("defaultFont", new Font("Segoe UI", Font.PLAIN, 13));
    }

    private MigrationProfile loadProfile() {
        String resource = "/profiles/mc-1.21.1-neoforge-to-1.20.1-forge/profile.json";
        try (InputStream input = getClass().getResourceAsStream(resource)) {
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
        sidebar.setBorder(new EmptyBorder(22, 16, 18, 16));
        sidebar.setPreferredSize(new Dimension(258, 0));
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));

        JPanel brand = new JPanel(new BorderLayout(12, 0));
        brand.setOpaque(false);
        BridgeMark mark = new BridgeMark();
        mark.setPreferredSize(new Dimension(42, 42));
        brand.add(mark, BorderLayout.WEST);
        JPanel brandText = new JPanel();
        brandText.setOpaque(false);
        brandText.setLayout(new BoxLayout(brandText, BoxLayout.Y_AXIS));
        JLabel title = label("1N0F", 22, TEXT, Font.BOLD);
        JLabel subtitle = label("MIGRATION STUDIO", 10, MUTED, Font.BOLD);
        brandText.add(title);
        brandText.add(Box.createVerticalStrut(3));
        brandText.add(subtitle);
        brand.add(brandText, BorderLayout.CENTER);
        sidebar.add(brand);
        sidebar.add(Box.createVerticalStrut(42));
        sidebar.add(sectionLabel("WORKSPACE"));
        sidebar.add(Box.createVerticalStrut(10));
        addNavigation(sidebar, "Overview", "overview", "01");
        addNavigation(sidebar, "Project Scan", "scan", "02");
        addNavigation(sidebar, "Mappings", "mappings", "03");
        addNavigation(sidebar, "Validation", "validation", "04");
        addNavigation(sidebar, "Reports", "reports", "05");
        sidebar.add(Box.createVerticalGlue());
        sidebar.add(new javax.swing.JSeparator());
        sidebar.add(Box.createVerticalStrut(16));

        JPanel identity = new JPanel(new BorderLayout(10, 0));
        identity.setOpaque(false);
        AvatarBadge avatar = new AvatarBadge();
        avatar.setPreferredSize(new Dimension(42, 42));
        identity.add(avatar, BorderLayout.WEST);
        JPanel account = new JPanel();
        account.setOpaque(false);
        account.setLayout(new BoxLayout(account, BoxLayout.Y_AXIS));
        account.add(label("XINE", 12, TEXT, Font.BOLD));
        account.add(Box.createVerticalStrut(3));
        account.add(label("LOCAL OPERATOR", 9, MUTED, Font.PLAIN));
        identity.add(account, BorderLayout.CENTER);
        sidebar.add(identity);
        return sidebar;
    }

    private void addNavigation(JPanel sidebar, String title, String page, String index) {
        JButton button = new JButton();
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setBorder(new EmptyBorder(11, 10, 11, 10));
        button.setBackground(SIDEBAR);
        button.setForeground(MUTED);
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        JLabel number = label(index, 10, new Color(113, 126, 151), Font.BOLD);
        JLabel text = label(title, 13, MUTED, Font.PLAIN);
        row.add(number, BorderLayout.WEST);
        row.add(text, BorderLayout.CENTER);
        button.add(row);
        button.addActionListener(event -> showPage(page));
        navigationButtons.add(button);
        sidebar.add(button);
        sidebar.add(Box.createVerticalStrut(4));
    }

    private final List<JButton> navigationButtons = new java.util.ArrayList<>();

    private JComponent buildWorkspace() {
        JPanel workspace = new JPanel(new BorderLayout());
        workspace.setBackground(ONYX);
        workspace.add(buildTopBar(), BorderLayout.NORTH);
        content.setBackground(ONYX);
        content.setBorder(new EmptyBorder(18, 24, 22, 24));
        workspace.add(content, BorderLayout.CENTER);
        return workspace;
    }

    private JComponent buildTopBar() {
        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(ONYX);
        top.setBorder(new EmptyBorder(17, 24, 14, 24));
        JLabel context = label("PROJECT WORKSPACE  /  " + profile.source().minecraft() + " → " + profile.target().minecraft(),
                11, MUTED, Font.BOLD);
        top.add(context, BorderLayout.WEST);
        JLabel state = label("ENGINE 0.1.0  •  LOCAL ONLY", 10, CYAN, Font.BOLD);
        top.add(state, BorderLayout.EAST);
        return top;
    }

    private JComponent buildStatusBar() {
        JPanel status = new JPanel(new BorderLayout());
        status.setBackground(new Color(5, 6, 9));
        status.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER));
        status.setBorder(new EmptyBorder(9, 18, 9, 18));
        statusLabel.setForeground(MUTED);
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 10));
        status.add(statusLabel, BorderLayout.WEST);
        JLabel profileLabel = label(profile.id(), 10, new Color(132, 144, 166), Font.PLAIN);
        status.add(profileLabel, BorderLayout.EAST);
        return status;
    }

    private void installPages() {
        content.add(buildOverview(), "overview");
        content.add(buildInventory(), "scan");
        content.add(buildMappings(), "mappings");
        content.add(buildValidation(), "validation");
        content.add(buildReports(), "reports");
    }

    private JComponent buildOverview() {
        JPanel page = pagePanel();
        page.add(pageHeading("Overview", "Scan a source project, inspect its structure, and preview the migration profile."), BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(projectCard());
        body.add(Box.createVerticalStrut(18));

        JPanel metrics = new JPanel(new java.awt.GridLayout(1, 4, 12, 0));
        metrics.setOpaque(false);
        metrics.add(metricCard("INVENTORIED FILES", fileMetric, CYAN));
        metrics.add(metricCard("MODULES", moduleMetric, BLUE));
        metrics.add(metricCard("JAVA SOURCES", javaMetric, PURPLE));
        metrics.add(metricCard("SCAN FINDINGS", issueMetric, AMBER));
        body.add(metrics);
        body.add(Box.createVerticalStrut(18));
        body.add(pipelineCard());
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private JComponent projectCard() {
        JPanel card = panelCard();
        card.setLayout(new BorderLayout(0, 14));
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.add(label("SOURCE PROJECT", 11, CYAN, Font.BOLD), BorderLayout.WEST);
        heading.add(label("READ-ONLY SCAN", 10, MUTED, Font.BOLD), BorderLayout.EAST);
        card.add(heading, BorderLayout.NORTH);

        JPanel inputRow = new JPanel(new BorderLayout(10, 0));
        inputRow.setOpaque(false);
        projectPathField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        projectPathField.setToolTipText("Choose the root directory of the source mod project");
        inputRow.add(projectPathField, BorderLayout.CENTER);
        JButton browse = secondaryButton("Browse");
        browse.addActionListener(event -> browseProject());
        inputRow.add(browse, BorderLayout.EAST);

        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        JButton scan = primaryButton("Scan project");
        scan.addActionListener(event -> scanProject());
        JButton plan = secondaryButton("Preview migration plan");
        plan.addActionListener(event -> previewPlan());
        JButton migrate = secondaryButton("Create strict migration");
        migrate.addActionListener(event -> createMigration());
        actions.add(scan);
        actions.add(plan);
        actions.add(migrate);

        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(false);
        center.add(inputRow, BorderLayout.NORTH);
        center.add(actions, BorderLayout.SOUTH);
        card.add(center, BorderLayout.CENTER);
        return card;
    }

    private JComponent pipelineCard() {
        JPanel card = panelCard();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.add(label("MIGRATION PIPELINE", 11, CYAN, Font.BOLD));
        card.add(Box.createVerticalStrut(14));
        String[] stages = {
                "01   Project inventory",
                "02   Dependency and API analysis",
                "03   Rule-backed transformation",
                "04   Target build and runtime validation"
        };
        String[] details = {
                "File accounting, modules, source sets and hashes",
                "Exact symbol matching and explicit blockers",
                "Isolated output with a per-file transformation report",
                "Separate build, runtime and parity evidence"
        };
        for (int index = 0; index < stages.length; index++) {
            JPanel row = new JPanel(new BorderLayout(16, 0));
            row.setOpaque(false);
            row.setBorder(new EmptyBorder(5, 0, 10, 0));
            JLabel stage = label(stages[index], 13, TEXT, Font.BOLD);
            JLabel note = label(details[index], 11, MUTED, Font.PLAIN);
            row.add(stage, BorderLayout.NORTH);
            row.add(note, BorderLayout.SOUTH);
            card.add(row);
        }
        return card;
    }

    private JComponent buildInventory() {
        JPanel page = pagePanel();
        page.add(pageHeading("Project Scan", "Every discovered regular file is classified and included in the inventory."), BorderLayout.NORTH);
        String[] columns = {"FILE", "TYPE", "MODULE", "SOURCE SET", "SIZE", "SHA-256"};
        JTable table = new JTable(inventoryModel);
        styleTable(table);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        scroll.getViewport().setBackground(PANEL);
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    private JComponent buildMappings() {
        JPanel page = pagePanel();
        page.add(pageHeading("Mappings", "Exact type mappings bundled in the selected source-to-target profile."), BorderLayout.NORTH);
        DefaultTableModel model = new DefaultTableModel(new Object[]{"SOURCE SYMBOL", "TARGET SYMBOL", "CLASS", "RATIONALE"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        profile.symbolMappings().forEach(mapping -> model.addRow(new Object[]{
                mapping.source(), mapping.target(), mapping.classification(), mapping.explanation()
        }));
        JTable table = new JTable(model);
        styleTable(table);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    private JComponent buildValidation() {
        JPanel page = pagePanel();
        page.add(pageHeading("Validation", "A scan or successful transformation is not proof of runtime parity."), BorderLayout.NORTH);
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBackground(PANEL);
        area.setForeground(TEXT);
        area.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        area.setBorder(new EmptyBorder(16, 16, 16, 16));
        area.setText(validationText());
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    private JComponent buildReports() {
        JPanel page = pagePanel();
        page.add(pageHeading("Reports", "The report distinguishes scan coverage, transformations, blockers, and validation evidence."), BorderLayout.NORTH);
        JTextArea area = new JTextArea();
        area.setName("report-area");
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBackground(PANEL);
        area.setForeground(TEXT);
        area.setFont(new Font("Consolas", Font.PLAIN, 12));
        area.setBorder(new EmptyBorder(16, 16, 16, 16));
        area.setText("No project scanned yet.\n\nChoose a project in Overview and run Project Scan.");
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    private void browseProject() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select source project directory");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            projectPathField.setText(chooser.getSelectedFile().toPath().toString());
        }
    }

    private void scanProject() {
        Path project = selectedProject();
        if (project == null) return;
        setBusy(true, "SCANNING PROJECT");
        new SwingWorker<ProjectSnapshot, Void>() {
            @Override
            protected ProjectSnapshot doInBackground() throws Exception {
                return scanner.scan(project);
            }

            @Override
            protected void done() {
                try {
                    snapshot = get();
                    lastPlan = null;
                    updateMetrics();
                    updateInventory();
                    updateReport("SCAN COMPLETE", snapshot.files().size() + " files across "
                            + snapshot.modules().size() + " module(s).");
                    statusLabel.setText("SCAN COMPLETE  •  SOURCE PROJECT WAS NOT MODIFIED");
                } catch (Exception exception) {
                    showFailure("Project scan failed", exception);
                } finally {
                    setBusy(false, "");
                }
            }
        }.execute();
    }

    private void previewPlan() {
        Path project = selectedProject();
        if (project == null) return;
        setBusy(true, "ANALYZING PROFILE");
        new SwingWorker<MigrationPlan, Void>() {
            @Override
            protected MigrationPlan doInBackground() throws Exception {
                return migrationService.plan(project, profile);
            }

            @Override
            protected void done() {
                try {
                    lastPlan = get();
                    updateReport("PLAN COMPLETE",
                            "Blockers: " + lastPlan.blockerCount() + "   Warnings: " + lastPlan.warningCount()
                                    + "   Exact mappings: " + lastPlan.knownMappings());
                    showPlan(lastPlan);
                    statusLabel.setText(lastPlan.blockerCount() == 0
                            ? "PLAN COMPLETE  •  STRICT MIGRATION AVAILABLE"
                            : "PLAN BLOCKED  •  RESOLVE UNSUPPORTED ITEMS FIRST");
                } catch (Exception exception) {
                    showFailure("Migration analysis failed", exception);
                } finally {
                    setBusy(false, "");
                }
            }
        }.execute();
    }

    private void createMigration() {
        Path project = selectedProject();
        if (project == null) return;
        Path parent = project.getParent();
        String defaultOutput = (parent == null ? project : parent)
                .resolve(project.getFileName() + "-1n0f-output").toString();
        String target = JOptionPane.showInputDialog(
                this,
                "New output directory. The source project will remain unchanged.",
                defaultOutput
        );
        if (target == null || target.isBlank()) return;
        Path output = Path.of(target.trim());
        setBusy(true, "CREATING STAGED OUTPUT");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                migrationService.migrate(project, output, profile, false);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    updateReport("TRANSFORMED", "Output created at " + output
                            + "\nSee 1N0F-MIGRATION-REPORT.md for applied mappings and findings."
                            + "\nBuild, startup, and gameplay parity have not been validated.");
                    statusLabel.setText("TRANSFORMED  •  BUILD AND RUNTIME VALIDATION NOT IMPLIED");
                    showPage("reports");
                    JOptionPane.showMessageDialog(StudioApplication.this,
                            "A separate output copy was created. The original project was not modified.",
                            "Migration output created",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    if (cause instanceof MigrationBlockedException blocked) {
                        lastPlan = blocked.plan();
                        showPlan(lastPlan);
                        showPage("reports");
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
            JOptionPane.showMessageDialog(this, "Choose a source project directory first.", "Project required",
                    JOptionPane.WARNING_MESSAGE);
            return null;
        }
        return Path.of(value);
    }

    private void updateMetrics() {
        fileMetric.setText(Integer.toString(snapshot.files().size()));
        moduleMetric.setText(Integer.toString(snapshot.modules().size()));
        javaMetric.setText(Long.toString(snapshot.javaFileCount()));
        issueMetric.setText(Integer.toString(snapshot.issues().size()));
        revalidate();
        repaint();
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
                    humanSize(file.sizeBytes()),
                    file.sha256()
            });
        }
    }

    private void showPlan(MigrationPlan plan) {
        StringBuilder text = new StringBuilder();
        text.append("PROFILE  ").append(plan.profileName()).append('\n');
        text.append("FILES    ").append(plan.scannedFiles()).append('\n');
        text.append("JAVA     ").append(plan.javaFiles()).append('\n');
        text.append("MAPPED   ").append(plan.knownMappings()).append('\n');
        text.append("BLOCKERS ").append(plan.blockerCount()).append('\n');
        text.append("WARNINGS ").append(plan.warningCount()).append("\n\n");
        for (MigrationFinding finding : plan.findings()) {
            text.append(finding.severity()).append("  ").append(finding.code()).append('\n');
            if (!finding.relativePath().isBlank()) text.append("  ").append(finding.relativePath()).append('\n');
            text.append("  ").append(finding.message()).append('\n');
            if (!finding.symbol().isBlank()) text.append("  ").append(finding.symbol()).append('\n');
            text.append('\n');
        }
        updateReport("PLAN COMPLETE", text.toString());
        JOptionPane.showMessageDialog(this, text.toString(), "Migration plan", JOptionPane.INFORMATION_MESSAGE);
    }

    private void updateReport(String heading, String detail) {
        Component component = findByName(content, "report-area");
        if (component instanceof JTextArea area) {
            area.setText(heading + "\n" + "=".repeat(Math.min(heading.length(), 60)) + "\n\n" + detail);
            area.setCaretPosition(0);
        }
    }

    private static Component findByName(Component root, String name) {
        if (root instanceof JComponent component && name.equals(component.getName())) return root;
        if (root instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                Component found = findByName(child, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void setBusy(boolean busy, String message) {
        if (busy) statusLabel.setText(message);
        setCursor(busy ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR)
                : java.awt.Cursor.getDefaultCursor());
    }

    private void showFailure(String title, Exception exception) {
        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
        JOptionPane.showMessageDialog(this, cause.getMessage(), title, JOptionPane.ERROR_MESSAGE);
        statusLabel.setText("ACTION FAILED  •  SOURCE PROJECT UNCHANGED");
    }

    private void showPage(String page) {
        activePage = page;
        cardLayout.show(content, page);
        for (int index = 0; index < navigationButtons.size(); index++) {
            JButton button = navigationButtons.get(index);
            boolean selected = navigationPages[index].equals(page);
            button.setBackground(selected ? new Color(13, 36, 47) : SIDEBAR);
            button.setForeground(selected ? TEXT : MUTED);
            button.setBorder(selected
                    ? BorderFactory.createCompoundBorder(
                            BorderFactory.createMatteBorder(0, 2, 0, 0, CYAN),
                            new EmptyBorder(11, 8, 11, 10))
                    : new EmptyBorder(11, 10, 11, 10));
        }
    }

    private final String[] navigationPages = {"overview", "scan", "mappings", "validation", "reports"};

    private static String validationText() {
        return """
                CURRENT PROFILE: Minecraft 1.21.1 NeoForge -> Minecraft 1.20.1 Forge

                STRUCTURAL
                Project inventory, source sets, modules and file hashes.

                SOURCE TRANSFORM
                Exact Java AST mappings and unresolved source-loader imports.

                BUILD
                Not executed by this screen. Build-system conversion is not yet a supported automatic provider.

                RUNTIME
                Not checked. Client and dedicated-server startup evidence is required.

                GAMEPLAY PARITY
                Not checked. Registries, persistence, networking, world generation, resources and project-specific behavior need dedicated tests.

                STRICT MODE
                Unknown NeoForge imports, configured manual gates, parse errors and incompatible metadata stop output creation.
                """;
    }

    private static JPanel pagePanel() {
        JPanel page = new JPanel(new BorderLayout(0, 18));
        page.setOpaque(false);
        return page;
    }

    private static JComponent pageHeading(String title, String subtitle) {
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(label(title, 27, TEXT, Font.BOLD));
        heading.add(Box.createVerticalStrut(6));
        heading.add(label(subtitle, 12, MUTED, Font.PLAIN));
        heading.setBorder(new EmptyBorder(0, 0, 6, 0));
        return heading;
    }

    private static JPanel panelCard() {
        JPanel panel = new JPanel();
        panel.setBackground(PANEL);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                new EmptyBorder(18, 18, 18, 18)
        ));
        return panel;
    }

    private static JPanel metricCard(String title, JLabel value, Color accent) {
        JPanel card = panelCard();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        JLabel caption = label(title, 10, MUTED, Font.BOLD);
        value.setFont(new Font("Segoe UI", Font.BOLD, 27));
        value.setForeground(accent);
        card.add(caption);
        card.add(Box.createVerticalStrut(12));
        card.add(value);
        return card;
    }

    private static JLabel sectionLabel(String text) {
        return label(text, 10, new Color(117, 129, 152), Font.BOLD);
    }

    private static JLabel label(String text, int size, Color color, int weight) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("Segoe UI", weight, size));
        label.setForeground(color);
        return label;
    }

    private static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(new Color(17, 76, 96));
        button.setForeground(new Color(220, 250, 255));
        button.setBorder(new EmptyBorder(10, 16, 10, 16));
        button.setFocusPainted(false);
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        return button;
    }

    private static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(PANEL_HIGH);
        button.setForeground(TEXT);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                new EmptyBorder(9, 14, 9, 14)
        ));
        button.setFocusPainted(false);
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        return button;
    }

    private static void styleTable(JTable table) {
        table.setRowHeight(34);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setForeground(TEXT);
        table.setBackground(PANEL);
        table.setSelectionBackground(new Color(18, 64, 86));
        table.setSelectionForeground(Color.WHITE);
        table.setGridColor(BORDER);
        table.setShowVerticalLines(false);
        table.getTableHeader().setBackground(PANEL_HIGH);
        table.getTableHeader().setForeground(MUTED);
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 10));
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static final class BridgeMark extends JComponent {
        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int size = Math.min(getWidth(), getHeight());
            g.setColor(new Color(10, 15, 22));
            g.fillRoundRect(0, 0, size, size, 10, 10);
            g.setColor(TEXT);
            g.setStroke(new java.awt.BasicStroke(3.2f, java.awt.BasicStroke.CAP_SQUARE, java.awt.BasicStroke.JOIN_MITER));
            Path2D left = new Path2D.Float();
            left.moveTo(9, 12);
            left.lineTo(17, 12);
            left.lineTo(17, 30);
            left.lineTo(9, 30);
            g.draw(left);
            Path2D right = new Path2D.Float();
            right.moveTo(33, 12);
            right.lineTo(25, 12);
            right.lineTo(25, 30);
            right.lineTo(33, 30);
            g.draw(right);
            g.setColor(CYAN);
            g.setStroke(new java.awt.BasicStroke(3.2f, java.awt.BasicStroke.CAP_SQUARE, java.awt.BasicStroke.JOIN_MITER));
            g.drawLine(15, 21, 27, 21);
            g.drawLine(21, 16, 26, 21);
            g.drawLine(26, 21, 21, 26);
            g.dispose();
        }
    }

    private static final class AvatarBadge extends JComponent {
        private BufferedImage avatar;

        private AvatarBadge() {
            try (InputStream input = StudioApplication.class.getResourceAsStream("/brand/XineMain.png")) {
                if (input != null) {
                    avatar = colorCorrect(ImageIO.read(input));
                }
            } catch (Exception ignored) {
                avatar = null;
            }
        }

        private static BufferedImage colorCorrect(BufferedImage source) {
            if (source == null) return null;
            int crop = Math.min(source.getWidth(), source.getHeight());
            int x = (source.getWidth() - crop) / 2;
            int y = (source.getHeight() - crop) / 2;
            BufferedImage result = new BufferedImage(crop, crop, BufferedImage.TYPE_INT_ARGB);
            for (int row = 0; row < crop; row++) {
                for (int column = 0; column < crop; column++) {
                    int pixel = source.getRGB(x + column, y + row);
                    Color color = new Color(pixel, true);
                    float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
                    hsb[1] = Math.min(1f, hsb[1] * 1.18f);
                    hsb[2] = Math.max(0f, Math.min(1f, (hsb[2] - 0.5f) * 1.08f + 0.52f));
                    int corrected = Color.HSBtoRGB(hsb[0], hsb[1], hsb[2]);
                    result.setRGB(column, row, (color.getAlpha() << 24) | (corrected & 0x00FFFFFF));
                }
            }
            return result;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int side = Math.min(getWidth(), getHeight()) - 4;
            int x = (getWidth() - side) / 2;
            int y = (getHeight() - side) / 2;
            g.setColor(new Color(53, 216, 242, 36));
            g.fill(new Ellipse2D.Float(x - 2, y - 2, side + 4, side + 4));
            if (avatar != null) {
                g.setClip(new Ellipse2D.Float(x, y, side, side));
                g.drawImage(avatar, x, y, side, side, null);
                g.setClip(null);
            } else {
                g.setColor(PANEL_HIGH);
                g.fill(new Ellipse2D.Float(x, y, side, side));
                g.setColor(CYAN);
                g.setFont(new Font("Segoe UI", Font.BOLD, 15));
                g.drawString("X", x + side / 2 - 5, y + side / 2 + 5);
            }
            g.setColor(CYAN);
            g.setStroke(new java.awt.BasicStroke(1.5f));
            g.draw(new Ellipse2D.Float(x, y, side, side));
            g.dispose();
        }
    }
}
