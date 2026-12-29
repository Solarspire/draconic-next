package net.solarspire.draconicnext.neoforge;

import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.integration.computercraft.DEPeripherals;

/** Only touched while ComputerCraft is installed. */
final class ComputerCraftIntegration {
    private ComputerCraftIntegration() {}
    static void register(RegisterCapabilitiesEvent event) {
        var content = DraconicNext.content();
        event.registerBlockEntity(PeripheralCapability.get(), content.pylonEntity.get(), (pylon, side) -> new DEPeripherals.Pylon(pylon));
        event.registerBlockEntity(PeripheralCapability.get(), content.flowGateEntity.get(), (gate, side) -> new DEPeripherals.Gate(gate));
        event.registerBlockEntity(PeripheralCapability.get(), content.reactor.componentEntity.get(), (component, side) -> new DEPeripherals.Reactor(component));
    }
}
