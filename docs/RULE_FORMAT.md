# Rule format

Profiles are versioned JSON documents. This first iteration uses a deliberately small typed schema rather than an unrestricted scripting language.

## Profile fields

- id: stable kebab-case identifier.
- name: display name.
- source / target: Minecraft and loader versions.
- javaSource / javaTarget: source and target JVM language levels.
- symbolMappings: exact fully-qualified Java type import mappings.
- manualGates: AST identifier sets that must be reviewed or block strict mode.

## Symbol mapping

    {
      "source": "net.neoforged.bus.api.SubscribeEvent",
      "target": "net.minecraftforge.eventbus.api.SubscribeEvent",
      "classification": "CONSERVATIVE",
      "explanation": "Exact event annotation type mapping for this profile."
    }

The engine changes an import only when the exact source fully-qualified name matches. It updates matching type and annotation references only when the simple-name mapping is unambiguous.

Wildcard imports are not rewritten. Static imports are not rewritten by this initial transformer. Those cases must be reported and handled by a future rule provider.

## Manual gate

    {
      "id": "minecraft-data-components",
      "title": "Minecraft Data Components",
      "classification": "BLOCKED",
      "identifiers": ["DataComponentType", "DataComponents", "DataComponentPatch"],
      "explanation": "Requires semantic conversion to the target version's persistence and synchronization model."
    }

A gate is matched against Java AST identifiers rather than raw text. A match blocks strict migration.

## Prohibited rule behavior

- package-wide global text replacement;
- creating empty compatibility classes;
- dropping unsupported imports;
- silently changing runtime semantics;
- treating successful compilation as gameplay parity;
- marking a rule verified without fixtures and profile-specific tests.
