package net.solarspire.draconicnext.fabric;

import dan200.computercraft.api.peripheral.PeripheralLookup;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.integration.computercraft.DEPeripherals;

/** Only touched while ComputerCraft is installed. */
final class ComputerCraftIntegration {
    private ComputerCraftIntegration() {}
    static void register() {
        var content = DraconicNext.content();
        PeripheralLookup.get().registerForBlockEntity((pylon, side) -> new DEPeripherals.Pylon(pylon), content.pylonEntity.get());
        PeripheralLookup.get().registerForBlockEntity((gate, side) -> new DEPeripherals.Gate(gate), content.flowGateEntity.get());
        PeripheralLookup.get().registerForBlockEntity((component, side) -> new DEPeripherals.Reactor(component), content.reactor.componentEntity.get());
    }
}
