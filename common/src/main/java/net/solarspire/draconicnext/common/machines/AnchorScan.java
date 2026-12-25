package net.solarspire.draconicnext.common.machines;

/** On every entity: how many tags it had when they were last searched without finding a spawner anchor. */
public interface AnchorScan {
    int de$cleanTags();
    void de$setCleanTags(int count);
}
