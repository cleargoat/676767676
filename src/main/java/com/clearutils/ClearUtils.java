package com.clearutils;

import net.minecraftforge.fml.common.Mod;

@Mod(ClearUtils.ID)
public class ClearUtils {
    public static final String ID = "clearutils";

    public ClearUtils() {
        Net.register();
    }
}
