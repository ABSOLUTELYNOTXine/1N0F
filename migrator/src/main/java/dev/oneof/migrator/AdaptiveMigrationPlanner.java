package dev.oneof.migrator;

import dev.oneof.core.model.FileKind;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.ModuleModel;
import dev.oneof.core.model.ModuleRole;
import dev.oneof.core.model.ProjectFile;
import dev.oneof.core.model.ProjectSnapshot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

final class AdaptiveMigrationPlanner {
    static final int INPUT_COUNT = 128;
    static final int HIDDEN_COUNT = 64;
    static final int OUTPUT_COUNT = Strategy.values().length;
    private static final int EPOCHS = 240;
    private static final double LEARNING_RATE = 0.04;

    enum Strategy {
        PROJECT_LAYOUT,
        DIRECT_AST_RULES,
        REGISTRY_ADAPTERS,
        DATA_COMPONENT_ADAPTERS,
        NETWORK_ADAPTERS,
        EVENT_BUS_ADAPTERS,
        DEPENDENCY_MAPPING,
        RESOURCE_SCHEMA,
        WORLDGEN_ADAPTERS,
        MIXIN_VALIDATION,
        TARGET_BUILD_VERIFICATION,
        MANUAL_REVIEW
    }

    record Score(Strategy strategy, double confidence, String rationale) {
    }

    record TrainingSummary(int examples, int epochs, double initialLoss, double finalLoss) {
    }

    record Plan(List<Score> priorities, int workers, float[] features, TrainingSummary training) {
        Plan {
            priorities = List.copyOf(priorities);
            features = features.clone();
        }

        @Override
        public float[] features() {
            return features.clone();
        }

        List<MigrationFinding> findings() {
            List<MigrationFinding> result = new ArrayList<>();
            for (int index = 0; index < priorities.size(); index++) {
                Score score = priorities.get(index);
                result.add(new MigrationFinding(
                        MigrationFinding.Severity.INFO,
                        "ADAPTIVE_STRATEGY_PRIORITY",
                        "Neural planner priority " + (index + 1) + ": " + displayName(score.strategy())
                                + " (" + String.format(Locale.ROOT, "%.1f%%", score.confidence() * 100.0)
                                + "). " + score.rationale(),
                        "",
                        score.strategy().name()
                ));
            }
            result.add(new MigrationFinding(
                    MigrationFinding.Severity.INFO,
                    "ADAPTIVE_MODEL_TRAINING",
                    "Local 128-64-64-" + OUTPUT_COUNT + " model trained on " + training.examples()
                            + " curated expert scenarios for " + training.epochs() + " epochs; loss "
                            + String.format(Locale.ROOT, "%.4f", training.initialLoss()) + " -> "
                            + String.format(Locale.ROOT, "%.4f", training.finalLoss())
                            + ". This bootstrap corpus does not establish generalization to arbitrary mods.",
                    "",
                    "128-64-64-" + OUTPUT_COUNT
            ));
            result.add(new MigrationFinding(
                    MigrationFinding.Severity.INFO,
                    "ADAPTIVE_CPU_BUDGET",
                    "Java AST transformations use up to " + workers
                            + " parallel worker(s). Default: all detected logical processors. Override with "
                            + "-Doneof.cpu.workers=N or ONEOF_CPU_WORKERS=N.",
                    "",
                    Integer.toString(workers)
            ));
            return List.copyOf(result);
        }
    }

    private static final class Shared {
        private static final Network NETWORK = createNetwork();
        private static final TrainingSummary SUMMARY = NETWORK.summary();
    }

    Plan plan(
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection,
            MigrationProfile profile,
            ForgeBuildGenerator.BuildPlan buildPlan,
            DataComponentProjectLinkRule.Analysis componentAnalysis
    ) throws IOException {
        float[] features = features(snapshot, selection, profile, buildPlan, componentAnalysis);
        double[] probabilities = Shared.NETWORK.predict(features);
        boolean[] evidence = evidence(features);
        List<Score> priorities = new ArrayList<>();
        for (Strategy strategy : Strategy.values()) {
            if (evidence[strategy.ordinal()]) {
                priorities.add(new Score(strategy, probabilities[strategy.ordinal()], rationale(strategy)));
            }
        }
        priorities.sort(Comparator.comparingDouble(Score::confidence).reversed()
                .thenComparing(score -> score.strategy().ordinal()));
        return new Plan(priorities, workerCount(), features, Shared.SUMMARY);
    }

    TrainingSummary trainingSummary() {
        return Shared.SUMMARY;
    }

    static int workerCount() {
        int available = Math.max(1, Runtime.getRuntime().availableProcessors());
        String configured = System.getProperty("oneof.cpu.workers");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv("ONEOF_CPU_WORKERS");
        }
        if (configured == null || configured.isBlank()) return available;
        try {
            return Math.max(1, Math.min(available, Integer.parseInt(configured.trim())));
        } catch (NumberFormatException ignored) {
            return available;
        }
    }

    private static float[] features(
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection,
            MigrationProfile profile,
            ForgeBuildGenerator.BuildPlan buildPlan,
            DataComponentProjectLinkRule.Analysis componentAnalysis
    ) throws IOException {
        float[] f = new float[INPUT_COUNT];
        int java = 0;
        int json = 0;
        int textures = 0;
        int gradle = 0;
        int resources = 0;
        int data = 0;
        int nbt = 0;
        int selected = 0;
        int sourceModules = 0;
        boolean common = false;
        boolean neo = false;
        boolean fabric = false;
        boolean forge = false;
        boolean buildLogic = false;
        boolean unknown = false;
        for (ModuleModel module : snapshot.modules()) {
            switch (module.role()) {
                case COMMON -> common = true;
                case NEOFORGE -> neo = true;
                case FABRIC -> fabric = true;
                case FORGE -> forge = true;
                case BUILD_LOGIC -> buildLogic = true;
                case UNKNOWN -> unknown = true;
            }
            if (module.role() == ModuleRole.COMMON || module.role() == ModuleRole.NEOFORGE
                    || module.role() == ModuleRole.FABRIC || module.role() == ModuleRole.FORGE) sourceModules++;
        }

        boolean registry = false;
        boolean components = false;
        boolean network = false;
        boolean events = false;
        boolean subscribers = false;
        boolean worldgen = false;
        boolean mixins = false;
        boolean rendering = false;
        boolean metadata = false;
        boolean accessTransformer = false;

        for (ProjectLayoutSelector.SelectedFile selectedFile : selection.files()) {
            ProjectFile file = selectedFile.sourceFile();
            String path = file.relativePath().toLowerCase(Locale.ROOT).replace('\\', '/');
            boolean manual = selectedFile.outputPath().startsWith("1N0F-MANUAL-INPUTS/");
            if (!manual && (file.kind() == FileKind.JAVA || file.kind() == FileKind.KOTLIN
                    || file.kind() == FileKind.JSON || file.kind() == FileKind.TEXTURE
                    || file.kind() == FileKind.NBT || file.kind() == FileKind.RESOURCE
                    || file.kind() == FileKind.MIXIN_CONFIG || file.kind() == FileKind.ACCESS_TRANSFORMER)) selected++;

            if (file.kind() == FileKind.JAVA && selectedFile.transformJava()) {
                java++;
                String source = Files.readString(snapshot.root().resolve(file.relativePath()), StandardCharsets.UTF_8);
                String lower = source.toLowerCase(Locale.ROOT);
                registry |= source.contains("DeferredRegister") || source.contains("RegistryObject");
                components |= source.contains("DataComponentType") || source.contains("DataComponents");
                network |= source.contains("PayloadRegistrar") || source.contains("CustomPacketPayload")
                        || source.contains("StreamCodec") || source.contains("SimpleChannel");
                events |= source.contains("IEventBus") || source.contains("addListener(") || source.contains("post(event");
                subscribers |= source.contains("EventBusSubscriber") || source.contains("IModBusEvent");
                worldgen |= lower.contains("worldgen") || source.contains("ConfiguredFeature")
                        || source.contains("PlacedFeature") || source.contains("BiomeModifier");
                mixins |= lower.contains("mixin") || source.contains("@Mixin");
                rendering |= source.contains("ModelLayerLocation") || source.contains("BlockEntityRenderer")
                        || source.contains("RegisterShaders") || source.contains("RenderType");
            }

            if (file.kind() == FileKind.GRADLE) gradle++;
            if (file.kind() == FileKind.JSON) json++;
            if (file.kind() == FileKind.TEXTURE) textures++;
            if (file.kind() == FileKind.NBT) nbt++;
            if (file.kind() == FileKind.RESOURCE || file.kind() == FileKind.MIXIN_CONFIG
                    || file.kind() == FileKind.NBT || file.kind() == FileKind.ACCESS_TRANSFORMER) resources++;
            if (path.contains("/data/") || path.startsWith("data/")) data++;
            if (file.kind() == FileKind.TOML && path.contains("mods.toml")) metadata = true;
            if (file.kind() == FileKind.MIXIN_CONFIG || path.contains("mixin")) mixins = true;
            if (file.kind() == FileKind.ACCESS_TRANSFORMER) accessTransformer = true;
        }

        boolean dependencyIssue = buildPlan.findings().stream().anyMatch(finding ->
                finding.code().contains("DEPENDENCY") || finding.code().contains("MOD_ID"));
        boolean unknownImport = buildPlan.findings().stream()
                .anyMatch(finding -> finding.code().equals("UNKNOWN_SOURCE_IMPORT"));
        boolean languageIssue = selection.findings().stream()
                .anyMatch(finding -> finding.code().equals("JAVA_TARGET_LANGUAGE_LEVEL"));
        boolean manualGate = componentAnalysis.findings().stream()
                .anyMatch(finding -> finding.severity() == MigrationFinding.Severity.BLOCKER)
                || selection.findings().stream()
                .anyMatch(finding -> finding.severity() == MigrationFinding.Severity.BLOCKER);

        set(f, 0, profile.projectLayout().roleBased());
        set(f, 1, common);
        set(f, 2, neo);
        set(f, 3, fabric);
        set(f, 4, forge);
        set(f, 5, buildLogic);
        set(f, 6, sourceModules > 1 || profile.projectLayout().roleBased());
        set(f, 7, unknown);
        set(f, 8, buildPlan.configured());
        set(f, 9, components);
        set(f, 10, network);
        set(f, 11, events);
        set(f, 12, subscribers);
        set(f, 13, worldgen);
        set(f, 14, data > 0);
        set(f, 15, mixins);
        set(f, 16, accessTransformer);
        set(f, 17, textures > 0);
        set(f, 18, snapshot.files().stream().anyMatch(file -> file.kind() == FileKind.KOTLIN));
        set(f, 19, unknownImport);
        set(f, 20, dependencyIssue);
        set(f, 21, languageIssue);
        set(f, 22, manualGate);
        set(f, 23, java >= 50);
        set(f, 24, textures > 0);
        set(f, 25, json > 0);
        set(f, 26, nbt > 0);
        set(f, 27, metadata);
        set(f, 28, selection.files().stream().anyMatch(file -> file.sourceFile().relativePath().contains("generated")));
        set(f, 29, profile.javaSource() > profile.javaTarget());
        set(f, 30, sourceModules > 1);
        set(f, 31, registry);
        set(f, 40, registry);
        set(f, 41, components);
        set(f, 42, network);
        set(f, 43, events);
        set(f, 44, subscribers);
        set(f, 45, worldgen);
        set(f, 46, rendering);
        set(f, 47, mixins);
        set(f, 48, accessTransformer);
        set(f, 49, metadata);
        set(f, 50, dependencyIssue);
        set(f, 51, unknownImport);
        set(f, 52, languageIssue);
        set(f, 53, manualGate);
        f[32] = count(java);
        f[33] = count(snapshot.files().size());
        f[34] = count(snapshot.modules().size());
        f[35] = count(json);
        f[36] = count(textures);
        f[37] = count(resources);
        f[38] = count(data);
        f[39] = count(gradle);
        f[54] = count(selected);
        f[55] = count(sourceModules);
        f[56] = count(snapshot.issues().size());
        f[57] = count((int) selection.files().stream().filter(ProjectLayoutSelector.SelectedFile::transformJava).count());
        f[58] = count(componentAnalysis.findings().size());
        return f;
    }

    private static boolean[] evidence(float[] f) {
        boolean[] e = new boolean[OUTPUT_COUNT];
        e[Strategy.PROJECT_LAYOUT.ordinal()] = f[0] > 0.5F && f[6] > 0.5F;
        e[Strategy.DIRECT_AST_RULES.ordinal()] = f[2] > 0.5F && f[32] > 0.0F;
        e[Strategy.REGISTRY_ADAPTERS.ordinal()] = f[40] > 0.5F;
        e[Strategy.DATA_COMPONENT_ADAPTERS.ordinal()] = f[41] > 0.5F;
        e[Strategy.NETWORK_ADAPTERS.ordinal()] = f[42] > 0.5F;
        e[Strategy.EVENT_BUS_ADAPTERS.ordinal()] = f[43] > 0.5F;
        e[Strategy.DEPENDENCY_MAPPING.ordinal()] = f[8] > 0.5F || f[20] > 0.5F || f[34] > 0.15F;
        e[Strategy.RESOURCE_SCHEMA.ordinal()] = f[25] > 0.5F || f[14] > 0.5F || f[15] > 0.5F;
        e[Strategy.WORLDGEN_ADAPTERS.ordinal()] = f[45] > 0.5F || f[13] > 0.5F;
        e[Strategy.MIXIN_VALIDATION.ordinal()] = f[47] > 0.5F || f[48] > 0.5F;
        e[Strategy.TARGET_BUILD_VERIFICATION.ordinal()] = f[8] > 0.5F || f[39] > 0.0F;
        e[Strategy.MANUAL_REVIEW.ordinal()] = f[7] > 0.5F || f[18] > 0.5F || f[19] > 0.5F
                || f[20] > 0.5F || f[21] > 0.5F || f[22] > 0.5F;
        return e;
    }

    private static float count(int value) {
        return (float) Math.min(1.0, Math.log1p(Math.max(0, value)) / Math.log1p(1000.0));
    }

    private static void set(float[] values, int index, boolean value) {
        values[index] = value ? 1.0F : 0.0F;
    }

    private static String rationale(Strategy strategy) {
        return switch (strategy) {
            case PROJECT_LAYOUT -> "Role-based or multi-loader source modules were detected.";
            case DIRECT_AST_RULES -> "NeoForge Java sources can be evaluated by version-gated AST rules.";
            case REGISTRY_ADAPTERS -> "Registry declarations were detected in the selected Java sources.";
            case DATA_COMPONENT_ADAPTERS -> "Data Component APIs were detected; codec and callsite gates remain authoritative.";
            case NETWORK_ADAPTERS -> "Payload or channel APIs were detected; serialization and scheduling need proof.";
            case EVENT_BUS_ADAPTERS -> "Event bus APIs were detected; subscriber routing semantics need validation.";
            case DEPENDENCY_MAPPING -> "Build model or module structure requires dependency analysis.";
            case RESOURCE_SCHEMA -> "JSON, data-pack, mixin, or other schema-sensitive resources were detected.";
            case WORLDGEN_ADAPTERS -> "World-generation source or data resources were detected.";
            case MIXIN_VALIDATION -> "Mixin or access-transformer inputs were detected.";
            case TARGET_BUILD_VERIFICATION -> "A target Gradle build model is configured or can be generated.";
            case MANUAL_REVIEW -> "At least one feature currently requires conservative review.";
        };
    }

    private static String displayName(Strategy strategy) {
        return strategy.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static Network createNetwork() {
        List<Example> examples = corpus();
        Network network = new Network(0x1A0F64L);
        network.train(examples, EPOCHS, LEARNING_RATE);
        return network;
    }

    private static List<Example> corpus() {
        return List.of(
                sample(new int[]{2, 8, 23, 29, 31, 40}, Strategy.DIRECT_AST_RULES, Strategy.REGISTRY_ADAPTERS, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{0, 1, 2, 3, 4, 5, 6, 8, 23, 30, 50}, Strategy.PROJECT_LAYOUT, Strategy.DIRECT_AST_RULES, Strategy.DEPENDENCY_MAPPING, Strategy.TARGET_BUILD_VERIFICATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 9, 23, 29, 31, 41}, Strategy.DIRECT_AST_RULES, Strategy.DATA_COMPONENT_ADAPTERS, Strategy.MANUAL_REVIEW, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{2, 10, 23, 29, 42}, Strategy.DIRECT_AST_RULES, Strategy.NETWORK_ADAPTERS, Strategy.MANUAL_REVIEW, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{2, 11, 12, 23, 29, 43, 44}, Strategy.DIRECT_AST_RULES, Strategy.EVENT_BUS_ADAPTERS, Strategy.MANUAL_REVIEW, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{2, 13, 14, 17, 25, 45}, Strategy.RESOURCE_SCHEMA, Strategy.WORLDGEN_ADAPTERS, Strategy.MANUAL_REVIEW, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{2, 15, 16, 47, 48}, Strategy.RESOURCE_SCHEMA, Strategy.MIXIN_VALIDATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 17, 24, 46}, Strategy.DIRECT_AST_RULES, Strategy.RESOURCE_SCHEMA, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 18, 19, 22}, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 8, 20, 34, 39, 50}, Strategy.DEPENDENCY_MAPPING, Strategy.TARGET_BUILD_VERIFICATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 8, 23, 31, 40}, Strategy.DIRECT_AST_RULES, Strategy.REGISTRY_ADAPTERS, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{0, 1, 2, 6, 8, 13, 14, 25, 30, 45}, Strategy.PROJECT_LAYOUT, Strategy.DIRECT_AST_RULES, Strategy.DEPENDENCY_MAPPING, Strategy.RESOURCE_SCHEMA, Strategy.WORLDGEN_ADAPTERS, Strategy.TARGET_BUILD_VERIFICATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{0, 1, 2, 3, 6, 8, 10, 15, 18, 30, 42, 47}, Strategy.PROJECT_LAYOUT, Strategy.NETWORK_ADAPTERS, Strategy.RESOURCE_SCHEMA, Strategy.MIXIN_VALIDATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 9, 10, 11, 41, 42, 43}, Strategy.DATA_COMPONENT_ADAPTERS, Strategy.NETWORK_ADAPTERS, Strategy.EVENT_BUS_ADAPTERS, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 13, 14, 15, 16, 25, 26, 45, 47, 48}, Strategy.RESOURCE_SCHEMA, Strategy.WORLDGEN_ADAPTERS, Strategy.MIXIN_VALIDATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 3, 4, 6, 7, 18, 19, 20, 21, 22}, Strategy.PROJECT_LAYOUT, Strategy.DEPENDENCY_MAPPING, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 8, 11, 12, 23, 29, 43, 44}, Strategy.DIRECT_AST_RULES, Strategy.EVENT_BUS_ADAPTERS, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{2, 8, 10, 23, 29, 42, 50}, Strategy.DIRECT_AST_RULES, Strategy.NETWORK_ADAPTERS, Strategy.DEPENDENCY_MAPPING, Strategy.TARGET_BUILD_VERIFICATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{0, 1, 2, 3, 6, 8, 9, 10, 13, 15, 30, 41, 42, 45, 47}, Strategy.PROJECT_LAYOUT, Strategy.DATA_COMPONENT_ADAPTERS, Strategy.NETWORK_ADAPTERS, Strategy.RESOURCE_SCHEMA, Strategy.WORLDGEN_ADAPTERS, Strategy.MIXIN_VALIDATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 8, 17, 25, 27, 28, 39, 49}, Strategy.DIRECT_AST_RULES, Strategy.RESOURCE_SCHEMA, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{2, 7, 18, 19, 20, 21, 22, 51, 52, 53}, Strategy.MANUAL_REVIEW),
                sample(new int[]{0, 1, 2, 4, 6, 8, 10, 11, 13, 14, 16, 30, 42, 43, 45, 48}, Strategy.PROJECT_LAYOUT, Strategy.DIRECT_AST_RULES, Strategy.NETWORK_ADAPTERS, Strategy.EVENT_BUS_ADAPTERS, Strategy.WORLDGEN_ADAPTERS, Strategy.MIXIN_VALIDATION, Strategy.TARGET_BUILD_VERIFICATION, Strategy.MANUAL_REVIEW),
                sample(new int[]{2, 8, 9, 23, 29, 31, 40, 41}, Strategy.DIRECT_AST_RULES, Strategy.REGISTRY_ADAPTERS, Strategy.DATA_COMPONENT_ADAPTERS, Strategy.TARGET_BUILD_VERIFICATION),
                sample(new int[]{2, 3, 6, 8, 10, 13, 14, 18, 20, 22, 30, 42, 45, 50}, Strategy.PROJECT_LAYOUT, Strategy.NETWORK_ADAPTERS, Strategy.DEPENDENCY_MAPPING, Strategy.RESOURCE_SCHEMA, Strategy.WORLDGEN_ADAPTERS, Strategy.MANUAL_REVIEW),
                sample(new int[]{0, 1, 2, 3, 4, 5, 6, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 23, 25, 26, 27, 28, 29, 30, 31, 40, 41, 42, 43, 45, 47, 48}, Strategy.PROJECT_LAYOUT, Strategy.DIRECT_AST_RULES, Strategy.REGISTRY_ADAPTERS, Strategy.DATA_COMPONENT_ADAPTERS, Strategy.NETWORK_ADAPTERS, Strategy.EVENT_BUS_ADAPTERS, Strategy.DEPENDENCY_MAPPING, Strategy.RESOURCE_SCHEMA, Strategy.WORLDGEN_ADAPTERS, Strategy.MIXIN_VALIDATION, Strategy.TARGET_BUILD_VERIFICATION, Strategy.MANUAL_REVIEW)
        );
    }

    private static Example sample(int[] active, Strategy... targets) {
        float[] input = new float[INPUT_COUNT];
        for (int index : active) input[index] = 1.0F;
        double[] output = new double[OUTPUT_COUNT];
        for (Strategy target : targets) output[target.ordinal()] = 1.0;
        return new Example(input, output);
    }

    private record Example(float[] input, double[] target) {
    }

    private static final class Network {
        private final double[][] w1 = new double[HIDDEN_COUNT][INPUT_COUNT];
        private final double[] b1 = new double[HIDDEN_COUNT];
        private final double[][] w2 = new double[HIDDEN_COUNT][HIDDEN_COUNT];
        private final double[] b2 = new double[HIDDEN_COUNT];
        private final double[][] w3 = new double[OUTPUT_COUNT][HIDDEN_COUNT];
        private final double[] b3 = new double[OUTPUT_COUNT];
        private TrainingSummary summary = new TrainingSummary(0, 0, 0.0, 0.0);

        private Network(long seed) {
            SplittableRandom random = new SplittableRandom(seed);
            initialize(w1, random);
            initialize(w2, random);
            initialize(w3, random);
        }

        private static void initialize(double[][] weights, SplittableRandom random) {
            double limit = Math.sqrt(6.0 / (weights[0].length + weights.length));
            for (double[] row : weights) {
                for (int index = 0; index < row.length; index++) row[index] = random.nextDouble(-limit, limit);
            }
        }

        private void train(List<Example> examples, int epochs, double learningRate) {
            double initial = loss(examples);
            for (int epoch = 0; epoch < epochs; epoch++) {
                double[][] gw1 = new double[HIDDEN_COUNT][INPUT_COUNT];
                double[] gb1 = new double[HIDDEN_COUNT];
                double[][] gw2 = new double[HIDDEN_COUNT][HIDDEN_COUNT];
                double[] gb2 = new double[HIDDEN_COUNT];
                double[][] gw3 = new double[OUTPUT_COUNT][HIDDEN_COUNT];
                double[] gb3 = new double[OUTPUT_COUNT];
                double scale = 1.0 / (examples.size() * OUTPUT_COUNT);

                for (Example example : examples) {
                    Forward pass = forward(example.input());
                    double[] d3 = new double[OUTPUT_COUNT];
                    double[] d2 = new double[HIDDEN_COUNT];
                    double[] d1 = new double[HIDDEN_COUNT];
                    for (int output = 0; output < OUTPUT_COUNT; output++) {
                        d3[output] = pass.output()[output] - example.target()[output];
                        gb3[output] += d3[output] * scale;
                        for (int hidden = 0; hidden < HIDDEN_COUNT; hidden++) {
                            gw3[output][hidden] += d3[output] * pass.h2()[hidden] * scale;
                        }
                    }
                    for (int hidden = 0; hidden < HIDDEN_COUNT; hidden++) {
                        double propagated = 0.0;
                        for (int output = 0; output < OUTPUT_COUNT; output++) propagated += w3[output][hidden] * d3[output];
                        d2[hidden] = propagated * (1.0 - pass.h2()[hidden] * pass.h2()[hidden]);
                        gb2[hidden] += d2[hidden] * scale;
                        for (int previous = 0; previous < HIDDEN_COUNT; previous++) {
                            gw2[hidden][previous] += d2[hidden] * pass.h1()[previous] * scale;
                        }
                    }
                    for (int hidden = 0; hidden < HIDDEN_COUNT; hidden++) {
                        double propagated = 0.0;
                        for (int next = 0; next < HIDDEN_COUNT; next++) propagated += w2[next][hidden] * d2[next];
                        d1[hidden] = propagated * (1.0 - pass.h1()[hidden] * pass.h1()[hidden]);
                        gb1[hidden] += d1[hidden] * scale;
                        for (int input = 0; input < INPUT_COUNT; input++) {
                            gw1[hidden][input] += d1[hidden] * example.input()[input] * scale;
                        }
                    }
                }

                update(w1, gw1, learningRate);
                update(b1, gb1, learningRate);
                update(w2, gw2, learningRate);
                update(b2, gb2, learningRate);
                update(w3, gw3, learningRate);
                update(b3, gb3, learningRate);
            }
            summary = new TrainingSummary(examples.size(), epochs, initial, loss(examples));
        }

        private static void update(double[][] weights, double[][] gradients, double rate) {
            for (int row = 0; row < weights.length; row++) update(weights[row], gradients[row], rate);
        }

        private static void update(double[] weights, double[] gradients, double rate) {
            for (int index = 0; index < weights.length; index++) weights[index] -= rate * gradients[index];
        }

        private double[] predict(float[] input) {
            return forward(input).output().clone();
        }

        private double loss(List<Example> examples) {
            double total = 0.0;
            for (Example example : examples) {
                double[] output = forward(example.input()).output();
                for (int index = 0; index < OUTPUT_COUNT; index++) {
                    double p = Math.max(1.0e-9, Math.min(1.0 - 1.0e-9, output[index]));
                    total -= example.target()[index] * Math.log(p)
                            + (1.0 - example.target()[index]) * Math.log(1.0 - p);
                }
            }
            return total / (examples.size() * OUTPUT_COUNT);
        }

        private Forward forward(float[] input) {
            if (input.length != INPUT_COUNT) throw new IllegalArgumentException("Expected 128 input features.");
            double[] h1 = new double[HIDDEN_COUNT];
            double[] h2 = new double[HIDDEN_COUNT];
            double[] output = new double[OUTPUT_COUNT];
            for (int row = 0; row < HIDDEN_COUNT; row++) {
                double sum = b1[row];
                for (int column = 0; column < INPUT_COUNT; column++) sum += w1[row][column] * input[column];
                h1[row] = Math.tanh(sum);
            }
            for (int row = 0; row < HIDDEN_COUNT; row++) {
                double sum = b2[row];
                for (int column = 0; column < HIDDEN_COUNT; column++) sum += w2[row][column] * h1[column];
                h2[row] = Math.tanh(sum);
            }
            for (int row = 0; row < OUTPUT_COUNT; row++) {
                double sum = b3[row];
                for (int column = 0; column < HIDDEN_COUNT; column++) sum += w3[row][column] * h2[column];
                output[row] = sigmoid(sum);
            }
            return new Forward(h1, h2, output);
        }

        private static double sigmoid(double value) {
            if (value >= 0.0) {
                double exponential = Math.exp(-value);
                return 1.0 / (1.0 + exponential);
            }
            double exponential = Math.exp(value);
            return exponential / (1.0 + exponential);
        }

        private TrainingSummary summary() {
            return summary;
        }

        private record Forward(double[] h1, double[] h2, double[] output) {
        }
    }
}
