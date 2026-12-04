package com.gamerforea.immersiveengineering;

import com.gamerforea.eventhelper.fake.FakePlayerContainer;
import com.gamerforea.eventhelper.fake.FakePlayerContainerEntity;
import com.gamerforea.eventhelper.util.EventUtils;
import com.mojang.authlib.GameProfile;
import cpw.mods.fml.common.Loader;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.config.Configuration;
import java.io.File;

/** Isolates the optional EventHelper integration from code used by both distributions. */
public final class Protection {
    private static final boolean SERVER_BUILD = Boolean.parseBoolean("@IE_SERVER_BUILD@");

    private static boolean enabled() {
        return SERVER_BUILD && Loader.isModLoaded("EventHelper");
    }

    public static Configuration getConfig(String name) {
        if (enabled()) return EventHelperBridge.getConfig(name);
        Configuration config = new Configuration(new File(Loader.instance().getConfigDir(), name + ".cfg"));
        config.load();
        return config;
    }

    public static boolean cantBreak(EntityPlayer player, int x, int y, int z) {
        return enabled() && EventHelperBridge.cantBreak(player, x, y, z);
    }

    public static boolean cantDamage(Entity player, Entity target) {
        return enabled() && EventHelperBridge.cantDamage(player, target);
    }

    public static final class Owner {
        private final Backend backend;
        public Owner(GameProfile profile, Entity entity) {
            backend = enabled() ? EventHelperBridge.owner(profile, entity) : null;
        }
        public void setRealPlayer(EntityPlayer player) { if (backend != null) backend.setRealPlayer(player); }
        public boolean cantBreak(int x, int y, int z) { return backend != null && backend.cantBreak(x, y, z); }
        public boolean cantDamage(Entity entity) { return backend != null && backend.cantDamage(entity); }
        public EntityPlayer get() { return backend == null ? null : backend.get(); }
        public void readFromNBT(NBTTagCompound nbt) { if (backend != null) backend.readFromNBT(nbt); }
        public void writeToNBT(NBTTagCompound nbt) { if (backend != null) backend.writeToNBT(nbt); }
    }

    private interface Backend {
        void setRealPlayer(EntityPlayer player);
        boolean cantBreak(int x, int y, int z);
        boolean cantDamage(Entity target);
        EntityPlayer get();
        void readFromNBT(NBTTagCompound nbt);
        void writeToNBT(NBTTagCompound nbt);
    }

    /** This class must only be loaded when EventHelper is present. */
    private static final class EventHelperBridge {
        static Configuration getConfig(String name) { return com.gamerforea.eventhelper.config.ConfigUtils.getConfig(name); }
        static boolean cantBreak(EntityPlayer player, int x, int y, int z) { return EventUtils.cantBreak(player, x, y, z); }
        static boolean cantDamage(Entity player, Entity target) { return EventUtils.cantDamage(player, target); }
        static Backend owner(GameProfile profile, Entity entity) {
            final FakePlayerContainer fake = new FakePlayerContainerEntity(profile, entity);
            return new Backend() {
                public void setRealPlayer(EntityPlayer player) { fake.setRealPlayer(player); }
                public boolean cantBreak(int x, int y, int z) { return fake.cantBreak(x, y, z); }
                public boolean cantDamage(Entity target) { return fake.cantDamage(target); }
                public EntityPlayer get() { return fake.get(); }
                public void readFromNBT(NBTTagCompound nbt) { fake.readFromNBT(nbt); }
                public void writeToNBT(NBTTagCompound nbt) { fake.writeToNBT(nbt); }
            };
        }
    }
}
