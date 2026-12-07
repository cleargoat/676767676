package com.clearutils;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Guarda en el mundo si la funcion esta activada. */
public class ClearData extends SavedData {
    public boolean enabled = true;

    public static ClearData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(ClearData::load, ClearData::new, "clearutils");
    }

    public static ClearData load(CompoundTag tag) {
        ClearData d = new ClearData();
        d.enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("enabled", enabled);
        return tag;
    }
}
