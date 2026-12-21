/*
 * BluSunrize
 * Copyright (c) 2026
 *
 * This code is licensed under "Blu's License of Common Sense"
 * Details can be found in the license file in the root folder of this project
 */

package blusunrize.immersiveengineering.mixin.coremods;

import blusunrize.immersiveengineering.common.util.FakePlayerUtil;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FakePlayer.class)
public class FakePlayerMixin
{
	@ModifyReturnValue(method = "canHarmPlayer", at = @At(value = "RETURN"))
	public boolean bulletFakePlayerCanHarmPlayers(boolean original)
	{
		return original || ((FakePlayer)(Object)this).getGameProfile().equals(FakePlayerUtil.IE_PROFILE);
	}
}
