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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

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
    private static final Color GREEN = new Color(48, 209, 88);
    private static final Color AMBER = new Color(255, 214, 10);
    private static final Color RED = new Color(255, 69, 58);
    private static final Color PINK = new Color(255, 55, 95);
    private static final Color MINT = new Color(99, 230, 190);

    private static final Set<String> PROJECT_SCAN_EXCLUSIONS = Set.of(
            ".git", ".gradle", ".idea", ".vscode", "build", "out", "target",
            "bin", "node_modules", "run", "logs", "cache"
    );

    private static final String UI_FONT_FAMILY =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")
                    ? "Helvetica Neue" : "Segoe UI";
    private static final String MONO_FONT_FAMILY =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")
                    ? "SF Mono" : "Consolas";

    private final JTextField projectPathField = new JTextField();
    private final JButton browseButton = secondaryButton("Browse");
    private final JButton clearButton = secondaryButton("Clear");
    private final JButton portButton = primaryButton("Port to Forge");

    private final JLabel profileLabel = label("", 11, SECONDARY, Font.PLAIN);
    private final JLabel outputHintLabel = label(
            "The original folder stays untouched. A new copy will be created beside it.",
            10, SECONDARY, Font.PLAIN
    );
    private final JLabel landingTitleLabel = label("Drop a mod source folder here", 17, TEXT, Font.PLAIN);
    private final JLabel landingDetailLabel = label("Gradle source project · not a JAR", 11, SECONDARY, Font.PLAIN);
    private final JLabel landingNoteLabel = label("Unsupported changes are reported instead of being guessed.", 10, TERTIARY, Font.PLAIN);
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
    private final JPanel outputActions = new JPanel(
            new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 7, 0)
    );
    private final JButton openFindingFileButton = secondaryButton("Open file");
    private final JButton copyFindingPathButton = secondaryButton("Copy path");

    private final DefaultTableModel findingsModel = new DefaultTableModel(
            new Object[]{"STATUS", "FILE", "ISSUE"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final List<MigrationFinding> displayedFindings = new ArrayList<>();
    private final JTextArea findingWhatArea = detailArea();
    private final JTextArea findingWhyArea = detailArea();
    private final JTextArea findingNextArea = detailArea();
    private final JLabel findingStatusLabel = label("NO ITEM SELECTED", 10, SECONDARY, Font.BOLD);
    private final JLabel findingTitleLabel = label("Select an item", 17, TEXT, Font.BOLD);

    private final ProjectMigrationService migrationService = new ProjectMigrationService();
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
        setMinimumSize(new Dimension(900, 620));
        setSize(1160, 760);
        setLocationRelativeTo(null);
        setBackground(CANVAS);
        setLayout(new BorderLayout());
        add(buildMainArea(), BorderLayout.CENTER);
        installProjectPathListener();
        installProjectDropSupport(getRootPane());
        updateOutputHint();
        updateActions();
    }

    static void configureTheme() {
        UIManager.put("Panel.background", CANVAS);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("TextField.background", SURFACE_HIGH);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", TEXT);
        UIManager.put("TextField.selectionBackground", new Color(92, 66, 36));
        UIManager.put("Component.accentColor", ORANGE);
        UIManager.put("Component.focusColor", ORANGE);
        UIManager.put("Component.arc", 0);
        UIManager.put("Button.arc", 12);
        UIManager.put("TextComponent.arc", 0);
        UIManager.put("ProgressBar.arc", 0);
        UIManager.put("ScrollBar.trackArc", 0);
        UIManager.put("ScrollBar.thumbArc", 0);
        UIManager.put("ScrollBar.width", 9);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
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

        JPanel content = new JPanel(new BorderLayout(0, 18));
        content.setBackground(CANVAS);
        content.setBorder(new EmptyBorder(24, 28, 18, 28));
        content.add(buildProjectRow(), BorderLayout.NORTH);

        resultHost.setBackground(CANVAS);
        resultHost.add(emptyProjectState(), "empty");
        resultHost.add(buildResultPanel(), "result");
        resultLayout.show(resultHost, "empty");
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
                new EmptyBorder(11, 28, 11, 28)
        ));

        JPanel brand = new JPanel(new BorderLayout(10, 0));
        brand.setOpaque(false);
        LogoMark mark = new LogoMark();
        mark.setPreferredSize(new Dimension(34, 34));
        brand.add(mark, BorderLayout.WEST);
        brand.add(label("1N0F", 19, TEXT, Font.BOLD), BorderLayout.CENTER);
        top.add(brand, BorderLayout.WEST);
        profileLabel.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 12));
        profileLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        profileLabel.setText("MC " + profile.source().minecraft() + " · " + profile.source().loader()
                + "  →  MC " + profile.target().minecraft() + " · " + profile.target().loader());
        top.add(profileLabel, BorderLayout.EAST);
        return top;
    }

    private JComponent buildProjectRow() {
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);

        projectPathField.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 13));
        projectPathField.setPreferredSize(new Dimension(260, 40));
        projectPathField.setToolTipText("Project folder");
        projectPathField.putClientProperty("JTextField.placeholderText", "Mod source folder");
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

        JPanel projectControls = new JPanel();
        projectControls.setOpaque(false);
        projectControls.setLayout(new BoxLayout(projectControls, BoxLayout.Y_AXIS));
        projectControls.add(row);
        projectControls.add(Box.createVerticalStrut(8));
        JPanel hintRow = new JPanel(new BorderLayout());
        hintRow.setOpaque(false);
        hintRow.add(outputHintLabel, BorderLayout.WEST);
        projectControls.add(hintRow);
        return projectControls;
    }

    private JComponent buildResultPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBackground(SURFACE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER, 1),
                new EmptyBorder(16, 17, 16, 17)
        ));

        JPanel header = new JPanel(new BorderLayout(12, 8));
        header.setOpaque(false);

        JPanel titleStack = new JPanel();
        titleStack.setOpaque(false);
        titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));
        titleStack.add(resultTitleLabel);
        titleStack.add(Box.createVerticalStrut(4));
        titleStack.add(resultSummaryLabel);
        header.add(titleStack, BorderLayout.WEST);

        outputActions.setOpaque(false);
        outputActions.setVisible(false);
        openOutputButton.addActionListener(event -> openOutputFolder());
        openReportButton.addActionListener(event -> openReportFile());
        copyReportButton.addActionListener(event -> copyReport());
        outputActions.add(openOutputButton);
        outputActions.add(openReportButton);
        outputActions.add(copyReportButton);
        header.add(outputActions, BorderLayout.EAST);

        outputPathField.setEditable(false);
        outputPathField.setFocusable(true);
        outputPathField.setFont(new Font(MONO_FONT_FAMILY, Font.PLAIN, 11));
        outputPathField.setBackground(SURFACE_HIGH);
        outputPathField.setForeground(SECONDARY);
        outputPathField.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER, 1),
                new EmptyBorder(7, 9, 7, 9)
        ));
        outputPathField.setVisible(false);

        JPanel heading = new JPanel(new BorderLayout(0, 9));
        heading.setOpaque(false);
        heading.add(header, BorderLayout.NORTH);
        heading.add(outputPathField, BorderLayout.CENTER);
        panel.add(heading, BorderLayout.NORTH);

        findingsTable = styleFindingsTable(new JTable(findingsModel));
        findingsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        findingsTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) updateFindingInspector(selectedFinding());
        });
        findingsTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && findingsTable.getSelectedRow() >= 0) {
                    openSelectedFindingFile();
                }
            }
        });

        JScrollPane findingsScroll = squareScrollPane(findingsTable);
        JPanel listPanel = new JPanel(new BorderLayout(0, 8));
        listPanel.setBackground(SURFACE);
        listPanel.add(label("What needs attention", 12, TEXT, Font.BOLD), BorderLayout.NORTH);
        listPanel.add(findingsScroll, BorderLayout.CENTER);

        JComponent inspector = buildFindingInspector();
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, listPanel, inspector);
        split.setResizeWeight(0.62);
        split.setDividerSize(7);
        split.setBorder(null);
        split.setBackground(SURFACE);
        split.setContinuousLayout(true);

        resultContent.setOpaque(false);
        resultContent.add(split, "items");
        resultContent.add(emptyState("No review items"), "none");
        panel.add(resultContent, BorderLayout.CENTER);

        openOutputButton.setEnabled(false);
        openReportButton.setEnabled(false);
        copyReportButton.setEnabled(false);
        openFindingFileButton.setEnabled(false);
        copyFindingPathButton.setEnabled(false);
        return panel;
    }

    private JComponent buildFindingInspector() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBackground(SURFACE);
        panel.setBorder(new EmptyBorder(0, 14, 0, 0));

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(findingStatusLabel);
        heading.add(Box.createVerticalStrut(8));
        heading.add(findingTitleLabel);
        panel.add(heading, BorderLayout.NORTH);

        JPanel details = new JPanel(new GridBagLayout());
        details.setOpaque(false);
        GridBagConstraints detail = new GridBagConstraints();
        detail.gridx = 0;
        detail.weightx = 1;
        detail.fill = GridBagConstraints.HORIZONTAL;
        detail.anchor = GridBagConstraints.NORTHWEST;
        detail.gridy = 0;
        details.add(detailSection("What was found", findingWhatArea), detail);
        detail.gridy++;
        detail.insets = new Insets(9, 0, 0, 0);
        details.add(detailSection("Why it matters", findingWhyArea), detail);
        detail.gridy++;
        details.add(detailSection("What to do next", findingNextArea), detail);
        detail.gridy++;
        detail.weighty = 1;
        detail.fill = GridBagConstraints.BOTH;
        details.add(Box.createGlue(), detail);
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
        footer.setPreferredSize(new Dimension(0, 31));
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
                new EmptyBorder(0, 28, 0, 28)
        ));
        statusLabel.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 10));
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

    private void installProjectPathListener() {
        projectPathField.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() {
                clearResult();
                updateOutputHint();
                updateActions();
            }

            @Override
            public void insertUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                changed();
            }
        });
    }

    private void browseProject() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose a NeoForge source project");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setApproveButtonText("Choose folder");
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
            selectProjectFolder(chooser.getSelectedFile().toPath());
        }
    }

    private void selectProjectFolder(Path folder) {
        Path normalized = folder.toAbsolutePath().normalize();
        if (!Files.isDirectory(normalized)) {
            setStatus("That item is not a folder.", AMBER);
            return;
        }
        String value = normalized.toString();
        if (value.equals(projectPathField.getText().trim())) {
            clearResult();
        } else {
            projectPathField.setText(value);
        }
        setStatus("Project selected.", SECONDARY);
        updateOutputHint();
        updateActions();
    }

    private void clearProject() {
        if (busy) return;
        projectPathField.setText("");
        selectedProject = null;
        clearResult();
        updateOutputHint();
        setStatus("Ready", SECONDARY);
        updateActions();
    }

    private void installProjectDropSupport(Component component) {
        if (component instanceof JComponent swingComponent
                && !(component instanceof JTextComponent)
                && !(component instanceof javax.swing.AbstractButton)) {
            swingComponent.setTransferHandler(projectDropHandler);
        }
        if (component instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                installProjectDropSupport(child);
            }
        }
    }

    private final class ProjectFolderTransferHandler extends TransferHandler {
        @Override
        public boolean canImport(TransferSupport support) {
            return !busy && support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) return false;
            try {
                List<File> files = (List<File>) support.getTransferable()
                        .getTransferData(DataFlavor.javaFileListFlavor);
                if (files.size() != 1) {
                    setStatus("Drop one project folder at a time.", AMBER);
                    return false;
                }
                Path dropped = files.getFirst().toPath();
                if (!Files.isDirectory(dropped)) {
                    setStatus("The dropped item is not a folder.", AMBER);
                    return false;
                }
                selectProjectFolder(dropped);
                return true;
            } catch (Exception exception) {
                setStatus("Could not read the dropped folder.", RED);
                return false;
            }
        }
    }

    private void portProject() {
        if (busy) return;
        Path project = selectedProjectPath();
        if (project == null) return;

        Path output = nextOutputPath(project);
        selectedProject = project;
        clearResult();
        setBusy(true, "Porting project…");

        new SwingWorker<MigrationResult, Void>() {
            @Override
            protected MigrationResult doInBackground() throws Exception {
                validateNeoForgeProject(project);
                return migrationService.migrate(project, output, profile, false);
            }

            @Override
            protected void done() {
                try {
                    showCompleted(get());
                } catch (Exception exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    if (cause instanceof MigrationBlockedException blocked) {
                        showBlocked(project, blocked.plan());
                    } else {
                        showFailure("Could not port project", exception);
                    }
                } finally {
                    setBusy(false, "");
                }
            }
        }.execute();
    }

    private Path selectedProjectPath() {
        String value = projectPathField.getText().trim();
        if (value.isEmpty()) {
            setStatus("Choose or drop a project folder first.", AMBER);
            return null;
        }
        try {
            Path project = Path.of(value).toRealPath();
            if (!Files.isDirectory(project)) {
                setStatus("The selected path is not a folder.", AMBER);
                return null;
            }
            return project;
        } catch (Exception exception) {
            showFailure("Invalid project folder", exception);
            return null;
        }
    }

    static Path nextOutputPath(Path source) {
        Path normalized = source.toAbsolutePath().normalize();
        Path parent = normalized.getParent();
        if (parent == null) {
            throw new IllegalArgumentException("The source project must have a parent folder.");
        }
        Path name = normalized.getFileName();
        String baseName = (name == null ? "project" : name.toString()) + "-forge-copy";
        Path candidate = parent.resolve(baseName);
        int suffix = 2;
        while (Files.exists(candidate)) {
            candidate = parent.resolve(baseName + "-" + suffix);
            suffix++;
        }
        return candidate;
    }

    static void validateNeoForgeProject(Path project) throws IOException {
        boolean hasGradleBuild = false;
        boolean hasNeoForgeMarker = false;

        try (var paths = Files.walk(project)) {
            for (Path file : paths.toList()) {
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                Path relative = project.relativize(file);
                boolean excluded = false;
                for (Path segment : relative) {
                    if (PROJECT_SCAN_EXCLUSIONS.contains(segment.toString())) {
                        excluded = true;
                        break;
                    }
                }
                if (excluded) continue;

                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.equals("build.gradle") || name.equals("build.gradle.kts")) {
                    hasGradleBuild = true;
                }
                if (name.equals("neoforge.mods.toml")) {
                    hasNeoForgeMarker = true;
                }

                boolean textSource = name.endsWith(".gradle") || name.endsWith(".gradle.kts")
                        || name.endsWith(".java") || name.endsWith(".kt") || name.endsWith(".toml")
                        || name.endsWith(".properties");
                if (textSource && Files.size(file) <= 2L * 1024L * 1024L) {
                    String contents = Files.readString(file, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                    if (contents.contains("net.neoforged") || contents.contains("neoforge")) {
                        hasNeoForgeMarker = true;
                    }
                }
                if (hasGradleBuild && hasNeoForgeMarker) break;
            }
        }

        if (!hasGradleBuild) {
            throw new IOException("This folder does not contain a Gradle build file. Choose the mod source folder, not a JAR or an extracted resource folder.");
        }
        if (!hasNeoForgeMarker) {
            throw new IOException("This profile ports NeoForge projects to Forge. No NeoForge build configuration, API import, or neoforge.mods.toml was found.");
        }
    }

    private void showBlocked(Path project, MigrationPlan plan) {
        selectedProject = project;
        outputDirectory = null;
        reportPath = null;
        outputPathField.setVisible(false);
        openOutputButton.setEnabled(false);
        openReportButton.setEnabled(false);
        copyReportButton.setEnabled(false);
        resultTitleLabel.setText("Port stopped");
        outputActions.setVisible(false);
        long blockers = plan.blockerCount();
        long reviews = plan.warningCount();
        resultSummaryLabel.setText(blockers + " item(s) must be fixed · " + reviews
                + " more to review · No copy was created");
        updateFindings(plan.findings());
        resultLayout.show(resultHost, "result");
        setStatus("Port stopped. The source project was not changed.", RED);
    }

    private void showCompleted(MigrationResult result) {
        selectedProject = result.source();
        outputDirectory = result.output();
        reportPath = outputDirectory.resolve("1N0F-MIGRATION-REPORT.md");
        outputPathField.setText(outputDirectory.toString());
        outputPathField.setVisible(true);

        openOutputButton.setEnabled(Files.isDirectory(outputDirectory));
        openReportButton.setEnabled(Files.isRegularFile(reportPath));
        copyReportButton.setEnabled(Files.isRegularFile(reportPath));

        resultTitleLabel.setText("Copy created");
        outputActions.setVisible(true);
        long reviewItems = result.findings().stream()
                .filter(finding -> finding.severity() != MigrationFinding.Severity.INFO)
                .count();
        int changedFiles = result.transformations().size();
        resultSummaryLabel.setText(changedFiles + " file(s) changed · " + reviewItems
                + " item(s) to review · Build and game tests not run");
        updateFindings(result.findings());
        resultLayout.show(resultHost, "result");

        if (reviewItems > 0) {
            setStatus("Copy created. Review the listed items; build and game tests have not run.", AMBER);
        } else {
            setStatus("Copy created. Build and Minecraft tests have not run.", GREEN);
        }
    }

    private void updateFindings(List<MigrationFinding> findings) {
        findingsModel.setRowCount(0);
        displayedFindings.clear();
        displayedFindings.addAll(findings);
        for (MigrationFinding finding : findings) {
            findingsModel.addRow(new Object[]{
                    statusText(finding.severity()),
                    finding.relativePath().isBlank() ? "—" : finding.relativePath(),
                    findingTableSummary(finding)
            });
        }

        if (findings.isEmpty()) {
            ((CardLayout) resultContent.getLayout()).show(resultContent, "none");
            updateFindingInspector(null);
            return;
        }

        ((CardLayout) resultContent.getLayout()).show(resultContent, "items");
        int firstBlocking = -1;
        for (int index = 0; index < findings.size(); index++) {
            if (findings.get(index).severity() == MigrationFinding.Severity.BLOCKER) {
                firstBlocking = index;
                break;
            }
        }
        int selected = firstBlocking >= 0 ? firstBlocking : 0;
        findingsTable.setRowSelectionInterval(selected, selected);
        updateFindingInspector(displayedFindings.get(selected));
    }

    private MigrationFinding selectedFinding() {
        if (findingsTable == null || findingsTable.getSelectedRow() < 0) return null;
        int row = findingsTable.convertRowIndexToModel(findingsTable.getSelectedRow());
        return row >= 0 && row < displayedFindings.size() ? displayedFindings.get(row) : null;
    }

    private void updateFindingInspector(MigrationFinding finding) {
        boolean selected = finding != null;
        openFindingFileButton.setEnabled(selected && hasSourceFile(finding.relativePath()));
        copyFindingPathButton.setEnabled(selected && !finding.relativePath().isBlank());

        if (!selected) {
            findingStatusLabel.setText("NO ITEM SELECTED");
            findingStatusLabel.setForeground(SECONDARY);
            findingTitleLabel.setText("Select an item");
            setDetailText(findingWhatArea, "");
            setDetailText(findingWhyArea, "");
            setDetailText(findingNextArea, "");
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
        String location = finding.relativePath().isBlank() ? "the project" : finding.relativePath();
        return switch (finding.code()) {
            case "UNKNOWN_SOURCE_IMPORT" -> new FindingExplanation(
                    "No verified Forge replacement",
                    "This file imports a NeoForge API that has no exact, tested Forge mapping in the current profile."
                            + (finding.symbol().isBlank() ? "" : "\n\nAPI: " + finding.symbol()),
                    "A package rename can compile while changing event flow, lifecycle, or runtime behaviour. The port stops rather than guessing.",
                    "Review every use of this API in " + location + ". Implement and test the matching Forge behaviour before porting again."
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
                        "Review its use in " + location + " and implement the equivalent Forge behaviour with a tested conversion."
                );
            }
            case "NEOFORGE_METADATA" -> new FindingExplanation(
                    "NeoForge metadata needs conversion",
                    "The project contains neoforge.mods.toml. Forge expects its own mod metadata file.",
                    "Without valid target metadata, Forge may not recognise the mod or its dependencies.",
                    "Create and verify the corresponding META-INF/mods.toml for Forge."
            );
            case "NEOFORGE_GRADLE_PLUGIN" -> new FindingExplanation(
                    "Build setup still targets NeoForge",
                    "A Gradle file references the NeoForge build plugin or NeoForge dependency coordinates.",
                    "The project cannot build against Forge while this build configuration remains unchanged.",
                    "Convert the build configuration to the selected ForgeGradle version, mappings, and dependencies."
            );
            case "JAVA_PARSE_ERROR" -> new FindingExplanation(
                    "Java source could not be read",
                    "The Java parser reported: " + finding.message(),
                    "The port cannot reliably inspect or rewrite a file it could not parse.",
                    "Fix the source error in " + location + " and run the port again."
            );
            case "KOTLIN_NOT_TRANSFORMED" -> new FindingExplanation(
                    "Kotlin file copied unchanged",
                    "This file is included in the copy, but this release has no Kotlin conversion engine.",
                    "It may still contain APIs that are unavailable in Forge.",
                    "Review the Kotlin implementation separately."
            );
            case "RESOURCE_NOT_TRANSFORMED" -> new FindingExplanation(
                    "Resource copied unchanged",
                    "This resource is included in the copy, but its format is not converted by this profile.",
                    "Loader-specific fields or paths may still be incompatible.",
                    "Check the resource against Forge's expected format and test it in the target game."
            );
            case "BUILD_CONFIGURATION_NOT_TRANSFORMED" -> new FindingExplanation(
                    "Build file copied unchanged",
                    "The Gradle file is included in the copy, but its configuration is not rewritten by this profile.",
                    "The build may still refer to plugins, dependencies, or tasks that are not available in Forge.",
                    "Review the Gradle plugins, repositories, dependencies, mappings, and tasks."
            );
            case "JAVA_LANGUAGE_LEVEL_REVIEW" -> new FindingExplanation(
                    "Java language level changed",
                    "The project changes from Java " + profile.javaSource() + " to Java " + profile.javaTarget()
                            + ". Newer Java syntax is not automatically rewritten.",
                    "Source code using newer language features may fail to compile.",
                    "Check the source for syntax that is not supported by the target Java version."
            );
            default -> new FindingExplanation(
                    "Item needs review",
                    finding.message(),
                    "The current profile cannot confirm that this part is safe to port automatically.",
                    "Review " + location + " and test the equivalent Forge behaviour."
            );
        };
    }

    private boolean hasSourceFile(String relativePath) {
        if (selectedProject == null || relativePath == null || relativePath.isBlank()) return false;
        Path root = selectedProject.toAbsolutePath().normalize();
        Path file = root.resolve(relativePath).normalize();
        return file.startsWith(root) && Files.isRegularFile(file);
    }

    private void openSelectedFindingFile() {
        MigrationFinding finding = selectedFinding();
        if (finding != null) openSourceFile(finding.relativePath());
    }

    private void openSourceFile(String relativePath) {
        if (!hasSourceFile(relativePath)) return;
        Path file = selectedProject.toAbsolutePath().normalize().resolve(relativePath).normalize();
        openWithDesktop(file, Desktop.Action.OPEN, "Could not open source file");
    }

    private void copySelectedFindingPath() {
        MigrationFinding finding = selectedFinding();
        if (finding == null || selectedProject == null || finding.relativePath().isBlank()) return;
        Path file = selectedProject.resolve(finding.relativePath()).normalize();
        if (file.startsWith(selectedProject.normalize())) {
            copyText(file.toString(), "File path copied");
        }
    }

    private void openOutputFolder() {
        if (outputDirectory != null && Files.isDirectory(outputDirectory)) {
            openWithDesktop(outputDirectory, Desktop.Action.OPEN, "Could not open output folder");
        }
    }

    private void openReportFile() {
        if (reportPath != null && Files.isRegularFile(reportPath)) {
            openWithDesktop(reportPath, Desktop.Action.OPEN, "Could not open report");
        }
    }

    private void copyReport() {
        if (reportPath == null || !Files.isRegularFile(reportPath)) return;
        try {
            copyText(Files.readString(reportPath), "Report copied");
        } catch (IOException exception) {
            showFailure("Could not read report", exception);
        }
    }

    private void openWithDesktop(Path path, Desktop.Action action, String title) {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(action)) {
                throw new IOException("This desktop environment does not support this action.");
            }
            Desktop.getDesktop().open(path.toFile());
        } catch (Exception exception) {
            showFailure(title, exception);
        }
    }

    private void copyText(String value, String successMessage) {
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(value), null);
            setStatus(successMessage, GREEN);
        } catch (Exception exception) {
            showFailure("Could not copy to clipboard", exception);
        }
    }

    private void clearResult() {
        displayedFindings.clear();
        findingsModel.setRowCount(0);
        updateFindingInspector(null);
        outputDirectory = null;
        reportPath = null;
        outputPathField.setText("");
        outputPathField.setVisible(false);
        resultTitleLabel.setText("Result");
        resultSummaryLabel.setText("");
        outputActions.setVisible(false);
        openOutputButton.setEnabled(false);
        openReportButton.setEnabled(false);
        copyReportButton.setEnabled(false);
        resultLayout.show(resultHost, "empty");
    }

    private void setBusy(boolean value, String message) {
        busy = value;
        if (!message.isBlank()) setStatus(message, ORANGE);
        portButton.setText(value ? "Porting…" : "Port to Forge");
        updateLandingState();
        progressBar.setVisible(value);
        setCursor(value
                ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR)
                : java.awt.Cursor.getDefaultCursor());
        updateActions();
    }

    private void updateActions() {
        boolean hasPath = !projectPathField.getText().isBlank();
        boolean hasProjectFolder = hasProjectFolder();
        projectPathField.setEnabled(!busy);
        browseButton.setEnabled(!busy);
        clearButton.setVisible(hasPath);
        clearButton.setEnabled(!busy && hasPath);
        boolean canPort = !busy && hasProjectFolder;
        portButton.setEnabled(canPort);
        portButton.setBackground(canPort ? ORANGE : SURFACE_HIGH);
        portButton.setForeground(canPort ? new Color(27, 20, 10) : TERTIARY);
        portButton.setToolTipText(canPort ? "Create a Forge-target copy of this source project."
                : "Choose an existing project folder first.");
        clearButton.getParent().revalidate();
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

    private void updateOutputHint() {
        String value = projectPathField.getText().trim();
        if (value.isEmpty()) {
            outputHintLabel.setText("Output: beside the source · original unchanged");
            outputHintLabel.setToolTipText(null);
        } else {
            try {
                Path source = Path.of(value).toAbsolutePath().normalize();
                if (!Files.isDirectory(source)) {
                    outputHintLabel.setText("Choose an existing project folder.");
                    outputHintLabel.setToolTipText(null);
                } else {
                    Path output = nextOutputPath(source);
                    outputHintLabel.setText("Output: " + output.getFileName()
                            + " · beside source · original unchanged");
                    outputHintLabel.setToolTipText(output.toString());
                }
            } catch (RuntimeException exception) {
                outputHintLabel.setText("Choose an existing project folder.");
                outputHintLabel.setToolTipText(null);
            }
        }
        updateLandingState();
    }

    private void updateLandingState() {
        if (busy) {
            landingTitleLabel.setText("Porting project…");
            landingDetailLabel.setText("Checking and converting supported source changes.");
            landingNoteLabel.setText("The source folder remains untouched.");
            return;
        }

        String value = projectPathField.getText().trim();
        if (value.isEmpty()) {
            landingTitleLabel.setText("Drop a mod source folder here");
            landingDetailLabel.setText("Gradle source project · " + profile.source().loader() + " · not a JAR");
            landingNoteLabel.setText("Unsupported changes are reported instead of being guessed.");
            return;
        }

        try {
            Path source = Path.of(value).toAbsolutePath().normalize();
            if (Files.isDirectory(source)) {
                Path name = source.getFileName();
                landingTitleLabel.setText("Ready to port");
                landingDetailLabel.setText(name == null ? source.toString() : name.toString());
                landingNoteLabel.setText("Press Port to Forge to start.");
            } else {
                landingTitleLabel.setText("Folder not found");
                landingDetailLabel.setText("Choose or drop an existing source folder.");
                landingNoteLabel.setText("Nothing in the original project has been changed.");
            }
        } catch (RuntimeException exception) {
            landingTitleLabel.setText("Invalid folder path");
            landingDetailLabel.setText("Choose or drop an existing source folder.");
            landingNoteLabel.setText("Nothing in the original project has been changed.");
        }
    }

    private void showFailure(String title, Exception exception) {
        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
        String message = cause.getMessage() == null ? cause.toString() : cause.getMessage();
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
        setStatus("The port did not finish. The source project is unchanged.", RED);
    }

    private void setStatus(String message, Color color) {
        statusLabel.setText(message);
        statusLabel.setForeground(color);
    }

    private static String statusText(MigrationFinding.Severity severity) {
        return switch (severity) {
            case BLOCKER -> "Must fix";
            case WARNING -> "Review";
            case INFO -> "Info";
        };
    }

    private static String detailStatusText(MigrationFinding.Severity severity) {
        return switch (severity) {
            case BLOCKER -> "MUST BE FIXED";
            case WARNING -> "REVIEW";
            case INFO -> "INFORMATION";
        };
    }

    private static String findingTableSummary(MigrationFinding finding) {
        return switch (finding.code()) {
            case "UNKNOWN_SOURCE_IMPORT" -> "Unmapped NeoForge import";
            case "MANUAL_GATE" -> "Manual conversion required";
            case "NEOFORGE_METADATA" -> "Forge metadata required";
            case "NEOFORGE_GRADLE_PLUGIN" -> "NeoForge build plugin";
            case "JAVA_PARSE_ERROR" -> "Java parse error";
            case "KOTLIN_NOT_TRANSFORMED" -> "Kotlin not converted";
            case "RESOURCE_NOT_TRANSFORMED" -> "Resource not validated";
            case "BUILD_CONFIGURATION_NOT_TRANSFORMED" -> "Gradle not converted";
            case "JAVA_LANGUAGE_LEVEL_REVIEW" -> "Java level changed";
            default -> finding.message();
        };
    }

    private JPanel emptyProjectState() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);

        JPanel message = new JPanel();
        message.setOpaque(false);
        message.setLayout(new BoxLayout(message, BoxLayout.Y_AXIS));

        FolderDropMark mark = new FolderDropMark();
        mark.setAlignmentX(Component.CENTER_ALIGNMENT);
        landingTitleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        landingDetailLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        landingNoteLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        message.add(mark);
        message.add(Box.createVerticalStrut(15));
        message.add(landingTitleLabel);
        message.add(Box.createVerticalStrut(7));
        message.add(landingDetailLabel);
        message.add(Box.createVerticalStrut(10));
        message.add(landingNoteLabel);
        panel.add(message);
        return panel;
    }

    private static JPanel emptyState(String message) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        JLabel emptyLabel = label(message, 13, SECONDARY, Font.PLAIN);
        panel.add(emptyLabel);
        return panel;
    }

    private static JScrollPane squareScrollPane(Component view) {
        JScrollPane scroll = new JScrollPane(view);
        scroll.setOpaque(true);
        scroll.setBackground(SURFACE);
        scroll.setBorder(new LineBorder(BORDER, 1));
        scroll.getViewport().setBackground(SURFACE);
        scroll.getViewport().setOpaque(true);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.getHorizontalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private static JTextArea detailArea() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setForeground(SECONDARY);
        area.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 12));
        area.setBorder(new EmptyBorder(0, 0, 0, 0));
        area.setFocusable(false);
        area.setColumns(28);
        area.setRows(3);
        return area;
    }

    private static void setDetailText(JTextArea area, String value) {
        area.setText(value);
        int rows = 1;
        for (String line : value.split("\\R", -1)) {
            rows += Math.max(1, (line.length() + 39) / 40);
        }
        area.setRows(Math.min(80, Math.max(2, rows)));
        Dimension textSize = area.getPreferredSize();
        area.setMaximumSize(new Dimension(Integer.MAX_VALUE, textSize.height));
        area.revalidate();
        if (area.getParent() instanceof JPanel section) {
            Dimension sectionSize = section.getPreferredSize();
            section.setMaximumSize(new Dimension(Integer.MAX_VALUE, sectionSize.height));
        }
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

    private static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(ORANGE);
        button.setForeground(new Color(27, 20, 10));
        button.setBorder(new EmptyBorder(10, 17, 10, 17));
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setFont(new Font(UI_FONT_FAMILY, Font.BOLD, 12));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return button;
    }

    private static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setBackground(SURFACE_HIGH);
        button.setForeground(TEXT);
        button.setBorder(new EmptyBorder(9, 13, 9, 13));
        button.setFocusPainted(false);
        button.setOpaque(true);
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

    private static JTable styleFindingsTable(JTable table) {
        table.setRowHeight(36);
        table.setFont(new Font(UI_FONT_FAMILY, Font.PLAIN, 12));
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
        table.getTableHeader().setFont(new Font(UI_FONT_FAMILY, Font.BOLD, 10));
        table.getTableHeader().setPreferredSize(new Dimension(0, 32));
        table.getColumnModel().getColumn(0).setPreferredWidth(92);
        table.getColumnModel().getColumn(0).setMinWidth(82);
        table.getColumnModel().getColumn(1).setPreferredWidth(180);
        table.getColumnModel().getColumn(1).setMinWidth(130);
        table.getColumnModel().getColumn(2).setPreferredWidth(270);
        table.getColumnModel().getColumn(2).setMinWidth(180);

        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                    JTable source, Object value, boolean selected, boolean focused, int row, int column
            ) {
                super.getTableCellRendererComponent(source, value, selected, focused, row, column);
                setBorder(new EmptyBorder(0, 9, 0, 9));
                setBackground(selected ? ORANGE_SOFT : SURFACE);
                setForeground(column == 0 ? severityColor(value) : TEXT);
                if (column == 0) setFont(getFont().deriveFont(Font.BOLD));
                return this;
            }
        };
        table.getColumnModel().getColumn(0).setPreferredWidth(92);
        table.getColumnModel().getColumn(0).setMinWidth(82);
        table.getColumnModel().getColumn(1).setPreferredWidth(180);
        table.getColumnModel().getColumn(1).setMinWidth(130);
        table.getColumnModel().getColumn(2).setPreferredWidth(270);
        table.getColumnModel().getColumn(2).setMinWidth(180);
        for (int column = 0; column < table.getColumnCount(); column++) {
            table.getColumnModel().getColumn(column).setCellRenderer(renderer);
        }
        return table;
    }

    private static Color severityColor(Object value) {
        String severity = String.valueOf(value).toUpperCase(Locale.ROOT);
        if (severity.contains("MUST") || severity.contains("BLOCK")) return RED;
        if (severity.contains("REVIEW")) return ORANGE;
        if (severity.contains("INFO")) return MINT;
        return SECONDARY;
    }

    private static final class FolderDropMark extends JComponent {
        private FolderDropMark() {
            setPreferredSize(new Dimension(42, 34));
            setMinimumSize(new Dimension(42, 34));
            setMaximumSize(new Dimension(42, 34));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(SECONDARY);
            g.setStroke(new java.awt.BasicStroke(1.8f,
                    java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));

            Path2D folder = new Path2D.Float();
            folder.moveTo(4, 11);
            folder.lineTo(15, 11);
            folder.lineTo(19, 15);
            folder.lineTo(38, 15);
            folder.lineTo(38, 29);
            folder.lineTo(4, 29);
            folder.closePath();
            g.draw(folder);

            g.drawLine(21, 2, 21, 19);
            g.drawLine(16, 14, 21, 19);
            g.drawLine(26, 14, 21, 19);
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
            g.setStroke(new java.awt.BasicStroke(5.2f,
                    java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_MITER));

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
