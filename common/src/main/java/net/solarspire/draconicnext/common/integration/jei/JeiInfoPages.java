package net.solarspire.draconicnext.common.integration.jei;

import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/**
 * JEI information pages: how to build and run the multiblocks and special processes JEI recipes cannot show. Each
 * topic is a list of paragraphs ({@code jei.draconicnext.info.<topic>.<n>}) attached to the items it explains.
 */
final class JeiInfoPages {
    private record Topic(String key, int paragraphs, List<String> items) {}
    private static final List<Topic> TOPICS = List.of(
            new Topic("fusion", 3, List.of("fusion_crafting_core")),
            new Topic("fusion_injector", 4, List.of("fusion_crafting_injector_basic", "fusion_crafting_injector_wyvern",
                    "fusion_crafting_injector_draconic", "fusion_crafting_injector_chaotic")),
            new Topic("energy_core", 4, List.of("energy_storage_core")),
            new Topic("energy_stabilizer", 3, List.of("energy_core_stabilizer")),
            new Topic("energy_pylon", 2, List.of("energy_pylon")),
            new Topic("reactor", 4, List.of("reactor_core")),
            new Topic("reactor_stabilizer", 2, List.of("reactor_stabilizer")),
            new Topic("reactor_injector", 2, List.of("reactor_injector")),
            new Topic("receptacle", 3, List.of("dislocator_receptacle")),
            new Topic("infused_obsidian", 1, List.of("infused_obsidian")),
            new Topic("energy_infuser", 1, List.of("energy_infuser")),
            new Topic("dragon_heart", 1, List.of("dragon_heart")),
            new Topic("chaos_shard", 1, List.of("chaos_shard")),
            new Topic("ender_energy_manipulator", 1, List.of("ender_energy_manipulator")),
            new Topic("upgrade_key", 2, List.of()));

    static void register(IRecipeRegistration registration) {
        for (Topic topic : TOPICS) {
            List<String> names = topic.key.equals("upgrade_key") ? upgradeKeys() : topic.items;
            List<ItemStack> stacks = names.stream().flatMap(name -> DEJeiPlugin.item(name).stream()).map(ItemStack::new).toList();
            if (stacks.isEmpty()) continue;
            Component[] text = new Component[topic.paragraphs];
            for (int i = 0; i < text.length; i++) text[i] = Component.translatable("jei.draconicnext.info." + topic.key + "." + (i + 1));
            registration.addItemStackInfo(stacks, text);
        }
    }
    private static List<String> upgradeKeys() {
        return java.util.Arrays.stream(net.solarspire.draconicnext.api.tools.ToolUpgrade.values()).map(upgrade -> "tool_upgrade_" + upgrade.id()).toList();
    }
    private JeiInfoPages() {}
}
