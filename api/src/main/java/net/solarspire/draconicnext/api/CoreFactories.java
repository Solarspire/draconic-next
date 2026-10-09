package net.solarspire.draconicnext.api;

import java.util.List;
import java.util.ServiceLoader;

/** Select once at bootstrap. Alternate engines implement the same API and save schemas. */
public final class CoreFactories {
    public static final String CORE_PROPERTY = "draconicnext.core";
    private CoreFactories() {}

    public static CoreFactory load() {
        List<ServiceLoader.Provider<CoreFactory>> providers = ServiceLoader.load(CoreFactory.class).stream().toList();
        String requested = System.getProperty(CORE_PROPERTY, "");
        if (!requested.isBlank()) {
            return providers.stream().filter(provider -> provider.type().getName().equals(requested))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Requested DE core is not installed: " + requested)).get();
        }
        if (providers.size() != 1) throw new IllegalStateException("Expected one DE core provider; found " + providers.size()
                + ". Install a core or select one with -D" + CORE_PROPERTY + "=<provider class>.");
        return providers.getFirst().get();
    }
}
