package net.solarspire.draconicnext.common.integration.jade;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity;
import net.solarspire.draconicnext.common.tools.ToolTooltips;
import net.minecraft.resources.Identifier;
import snownee.jade.api.Accessor;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.view.ClientViewGroup;
import snownee.jade.api.view.EnergyView;
import snownee.jade.api.view.IClientExtensionProvider;
import snownee.jade.api.view.IServerExtensionProvider;
import snownee.jade.api.view.ViewGroup;
import java.util.List;

/**
 * Draconic Next energy as Jade's energy bar. Runs ahead of Jade's generic capability provider, so the bar looks the
 * same on both loaders and uses the mod's compact number format.
 */
final class JadeEnergy implements IServerExtensionProvider<EnergyView.Data> {
    static final JadeEnergy INSTANCE = new JadeEnergy();
    static final Identifier UID = DraconicNext.id("energy");

    @Override public Identifier getUid() { return UID; }

    @Override public List<ViewGroup<EnergyView.Data>> getGroups(Accessor<?> accessor) {
        if (!(accessor instanceof BlockAccessor block) || !(block.getBlockEntity() instanceof EnergyOwner owner)) return null;
        // An empty group list claims the block without drawing a bar.
        if (owner instanceof ReactorComponentBlockEntity) return List.of();
        var energy = owner.energy();
        long capacity = energy.limits().capacity();
        if (capacity <= 0) return List.of();
        return List.of(new ViewGroup<>(List.of(new EnergyView.Data(Math.min(energy.amount(), capacity), capacity))));
    }

    static final class Client implements IClientExtensionProvider<EnergyView.Data, EnergyView> {
        static final Client INSTANCE = new Client();

        @Override public Identifier getUid() { return UID; }

        @Override public List<ClientViewGroup<EnergyView>> getClientGroups(Accessor<?> accessor, List<ViewGroup<EnergyView.Data>> groups) {
            return groups.stream().map(group -> new ClientViewGroup<>(group.views.stream().filter(data -> data.capacity() > 0).map(data -> {
                var view = new EnergyView(ToolTooltips.formatNumber(data.current()), ToolTooltips.formatNumber(data.capacity()) + " FE");
                view.ratio = (float) ((double) data.current() / data.capacity());
                return view;
            }).toList())).toList();
        }
    }
}
