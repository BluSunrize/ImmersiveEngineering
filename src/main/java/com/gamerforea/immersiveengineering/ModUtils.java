package com.gamerforea.immersiveengineering;

import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayerFactory;
import com.mojang.authlib.GameProfile;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import java.util.UUID;

public final class ModUtils
{
	public static final GameProfile profile = new GameProfile(UUID.fromString("a61ca9cc-9d82-4b18-b04d-cf6302910ea5"), "[ImmersiveEngineering]");
	private static FakePlayer player = null;

	public static final FakePlayer getModFake(World world)
	{
		if (player == null)
			player = FakePlayerFactory.get((WorldServer) world, profile);
		else
			player.worldObj = world;

		return player;
	}
}