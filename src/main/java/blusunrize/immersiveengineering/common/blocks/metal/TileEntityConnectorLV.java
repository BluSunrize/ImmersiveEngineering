package blusunrize.immersiveengineering.common.blocks.metal;

import blusunrize.immersiveengineering.api.energy.IImmersiveConnectable;
import blusunrize.immersiveengineering.api.energy.ImmersiveNetHandler;
import blusunrize.immersiveengineering.api.energy.ImmersiveNetHandler.AbstractConnection;
import blusunrize.immersiveengineering.api.energy.ImmersiveNetHandler.Connection;
import blusunrize.immersiveengineering.api.energy.WireType;
import blusunrize.immersiveengineering.common.Config;
import blusunrize.immersiveengineering.common.blocks.TileEntityImmersiveConnectable;
import blusunrize.immersiveengineering.common.util.Lib;
import blusunrize.immersiveengineering.common.util.Utils;
import blusunrize.immersiveengineering.common.util.compat.GregTechHelper;
import blusunrize.immersiveengineering.common.util.compat.IC2Helper;
import blusunrize.immersiveengineering.common.util.compat.ModCompatability;
import cofh.api.energy.IEnergyHandler;
import cofh.api.energy.IEnergyReceiver;
import cpw.mods.fml.common.Optional;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import ic2.api.energy.tile.IEnergySink;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static blusunrize.immersiveengineering.common.util.Utils.toIIC;

@Optional.Interface(iface = "ic2.api.energy.tile.IEnergySink", modid = "IC2")
public class TileEntityConnectorLV extends TileEntityImmersiveConnectable implements IEnergyHandler, IEnergySink
{
	boolean inICNet = false;
	public int facing = 0;
	private long lastTransfer = -1;
	public int currentTickAccepted = 0;
	public static int[] connectorInputValues = {};
	public int energyStored = 0;

	@Override
	public void updateEntity()
	{
		if (!this.worldObj.isRemote)
		{
			if (Lib.IC2 && !this.inICNet)
			{
				IC2Helper.loadIC2Tile(this);
				this.inICNet = true;
			}
			if (this.energyStored > 0)
			{
				int temp = this.transferEnergy(this.energyStored, true, 0);
				if (temp > 0)
				{
					this.energyStored -= this.transferEnergy(temp, false, 0);
					this.markDirty();
				}
			}
			this.currentTickAccepted = 0;
		}
	}

	@Override
	public void invalidate()
	{
		super.invalidate();
		this.unload();
	}

	void unload()
	{
		if (Lib.IC2 && this.inICNet)
		{
			IC2Helper.unloadIC2Tile(this);
			this.inICNet = false;
		}
	}

	@Override
	public void onChunkUnload()
	{
		super.onChunkUnload();
		this.unload();
	}

	@Override
	public boolean canUpdate()
	{
		return true;
	}

	@Override
	protected boolean canTakeLV()
	{
		return true;
	}

	@Override
	public boolean isEnergyOutput()
	{
		ForgeDirection fd = ForgeDirection.getOrientation(this.facing);
		TileEntity tile = this.worldObj.getTileEntity(this.xCoord + fd.offsetX, this.yCoord + fd.offsetY, this.zCoord + fd.offsetZ);
		return tile != null && (tile instanceof IEnergyReceiver || Lib.IC2 && IC2Helper.isEnergySink(tile) || Lib.GREG && GregTechHelper.gregtech_isValidEnergyOutput(tile));
	}

	@Override
	public int outputEnergy(int amount, boolean simulate, int energyType)
	{
		// TODO gamerforEA code start
		if (amount <= 0)
			return 0;
		// TODO gamerforEA code end

		int acceptanceLeft = this.getMaxOutput() - this.currentTickAccepted;
		if (acceptanceLeft <= 0)
			return 0;

		int toAccept = Math.min(acceptanceLeft, amount);

		ForgeDirection fd = ForgeDirection.getOrientation(this.facing);
		TileEntity capacitor = this.worldObj.getTileEntity(this.xCoord + fd.offsetX, this.yCoord + fd.offsetY, this.zCoord + fd.offsetZ);
		int ret = 0;
		if (capacitor instanceof IEnergyReceiver && ((IEnergyReceiver) capacitor).canConnectEnergy(fd.getOpposite()))
			ret = ((IEnergyReceiver) capacitor).receiveEnergy(fd.getOpposite(), toAccept, simulate);
		else if (Lib.IC2 && IC2Helper.isAcceptingEnergySink(capacitor, this, fd.getOpposite()))
		{
			double left = IC2Helper.injectEnergy(capacitor, fd.getOpposite(), ModCompatability.convertRFtoEU(toAccept, this.getIC2Tier()), this.canTakeHV() ? 256 * 256 : this.canTakeMV() ? 128 * 128 : 32 * 32, simulate);
			ret = toAccept - ModCompatability.convertEUtoRF(left);
		}
		else if (Lib.GREG && GregTechHelper.gregtech_isValidEnergyOutput(capacitor))
		{
			long translAmount = (long) ModCompatability.convertRFtoEU(toAccept, this.getIC2Tier());
			long accepted = GregTechHelper.gregtech_outputGTPower(capacitor, (byte) fd.getOpposite().ordinal(), translAmount, 1L, simulate);
			ret = ModCompatability.convertEUtoRF(accepted);
		}
		if (!simulate)
			this.currentTickAccepted += ret;
		return ret;
	}

	@Override
	public void writeCustomNBT(NBTTagCompound nbt, boolean descPacket)
	{
		super.writeCustomNBT(nbt, descPacket);
		nbt.setInteger("facing", this.facing);
		nbt.setLong("lastTransfer", this.lastTransfer);
		nbt.setInteger("stored", this.energyStored);
	}

	@Override
	public void readCustomNBT(NBTTagCompound nbt, boolean descPacket)
	{
		super.readCustomNBT(nbt, descPacket);
		this.facing = nbt.getInteger("facing");
		this.lastTransfer = nbt.getLong("lastTransfer");
		this.energyStored = nbt.getInteger("stored");
	}

	@Override
	public Vec3 getRaytraceOffset(IImmersiveConnectable link)
	{
		ForgeDirection fd = ForgeDirection.getOrientation(this.facing).getOpposite();
		return Vec3.createVectorHelper(.5 + fd.offsetX * .0625, .5 + fd.offsetY * .0625, .5 + fd.offsetZ * .0625);
	}

	@Override
	public Vec3 getConnectionOffset(Connection con)
	{
		ForgeDirection fd = ForgeDirection.getOrientation(this.facing).getOpposite();
		double conRadius = con.cableType.getRenderDiameter() / 2;
		return Vec3.createVectorHelper(.5 - conRadius * fd.offsetX, .5 - conRadius * fd.offsetY, .5 - conRadius * fd.offsetZ);
	}

	@SideOnly(Side.CLIENT)
	private AxisAlignedBB renderAABB;

	@SideOnly(Side.CLIENT)
	@Override
	public AxisAlignedBB getRenderBoundingBox()
	{
		if (this.renderAABB == null)
		{
			if (Config.getBoolean("increasedRenderboxes"))
			{
				int inc = this.getRenderRadiusIncrease();
				this.renderAABB = AxisAlignedBB.getBoundingBox(this.xCoord - inc, this.yCoord - inc, this.zCoord - inc, this.xCoord + inc + 1, this.yCoord + inc + 1, this.zCoord + inc + 1);
			}
			else
				this.renderAABB = super.getRenderBoundingBox();
		}
		return this.renderAABB;
	}

	int getRenderRadiusIncrease()
	{
		return WireType.COPPER.getMaxLength();
	}

	@Override
	public boolean canConnectEnergy(ForgeDirection from)
	{
		return from.ordinal() == this.facing;
	}

	@Override
	public int receiveEnergy(ForgeDirection from, int maxReceive, boolean simulate)
	{
		if (this.worldObj.isRemote)
			return 0;
		if (this.worldObj.getTotalWorldTime() == this.lastTransfer)
			return 0;

		int accepted = Math.min(Math.min(this.getMaxOutput(), this.getMaxInput()), maxReceive);
		accepted = Math.min(this.getMaxOutput() - this.energyStored, accepted);
		if (accepted <= 0)
			return 0;

		if (!simulate)
		{
			this.energyStored += accepted;
			this.lastTransfer = this.worldObj.getTotalWorldTime();
			this.markDirty();
		}

		return accepted;
	}

	@Override
	public int getEnergyStored(ForgeDirection from)
	{
		return this.energyStored;
	}

	@Override
	public int getMaxEnergyStored(ForgeDirection from)
	{
		return this.getMaxInput();
	}

	@Override
	public int extractEnergy(ForgeDirection from, int maxExtract, boolean simulate)
	{
		return 0;
	}

	public int transferEnergy(int energy, boolean simulate, final int energyType)
	{
		int received = 0;
		if (!this.worldObj.isRemote)
		{
			Set<AbstractConnection> outputs = ImmersiveNetHandler.INSTANCE.getIndirectEnergyConnections(Utils.toCC(this), this.worldObj);
			if (outputs.size() < 1)
				return 0;

			int powerLeft = Math.min(Math.min(this.getMaxOutput(), this.getMaxInput()), energy);
			final int powerForSort = powerLeft;

			// TODO gamerforEA code start
			if (powerForSort <= 0)
				return 0;
			// TODO gamerforEA code end

			int sum = 0;
			HashMap<AbstractConnection, Integer> powerSorting = new HashMap<>();
			for (AbstractConnection con : outputs)
			{
				WireType cableType = con.cableType;

				// TODO gamerforEA code start
				if (cableType == null)
					continue;
				// TODO gamerforEA code end

				IImmersiveConnectable end = toIIC(con.end, this.worldObj);
				if (cableType != null && end != null)
				{
					int atmOut = Math.min(powerForSort, cableType.getTransferRate());
					int tempR = end.outputEnergy(atmOut, true, energyType);
					if (tempR > 0)
					{
						powerSorting.put(con, tempR);
						sum += tempR;
					}
				}
			}

			if (sum > 0)
			{
				// TODO gamerforEA code replace, old code:
				// for (AbstractConnection con : powerSorting.keySet())
				Map<Connection, Integer> transferedRates = ImmersiveNetHandler.INSTANCE.getTransferedRates(this.worldObj.provider.dimensionId);
				for (Map.Entry<AbstractConnection, Integer> entry : powerSorting.entrySet())
				// TODO gamerforEA code end
				{
					// TODO gamerforEA code start
					AbstractConnection con = entry.getKey();
					// TODO gamerforEA code end

					IImmersiveConnectable end = toIIC(con.end, this.worldObj);
					if (con.cableType != null && end != null)
					{
						// TODO gamerforEA code replace, old code:
						// int output = powerSorting.get(con);
						int output = entry.getValue();
						// TODO gamerforEA code end

						int tempR = end.outputEnergy(Math.min(output, con.cableType.getTransferRate()), true, energyType);
						int r = tempR;
						int maxInput = this.getMaxInput();
						tempR -= (int) Math.max(0, Math.floor(tempR * con.getPreciseLossRate(tempR, maxInput)));
						end.outputEnergy(tempR, simulate, energyType);

						// TODO gamerforEA code start
						if (!simulate && con.subConnections.length > 0)
						// TODO gamerforEA code end
						{
							float mod = (maxInput - tempR) / (float) maxInput / .25f * .1f;

							HashSet<IImmersiveConnectable> passedConnectors = new HashSet<>();
							float intermediaryLoss = 0;
							for (Connection sub : con.subConnections)
							{
								float length = sub.length / (float) sub.cableType.getMaxLength();
								float baseLoss = (float) sub.cableType.getLossRatio();
								intermediaryLoss = MathHelper.clamp_float(intermediaryLoss + length * (baseLoss + baseLoss * mod), 0, 1);

								// TODO gamerforEA code clear:
								// Map<Connection, Integer> transferedRates = ImmersiveNetHandler.INSTANCE.getTransferedRates(this.worldObj.provider.dimensionId);

								int transferredPerCon = transferedRates.getOrDefault(sub, 0) + r;
								if (!simulate)
								{
									transferedRates.put(sub, transferredPerCon);
									IImmersiveConnectable subStart = toIIC(sub.start, this.worldObj);
									IImmersiveConnectable subEnd = toIIC(sub.end, this.worldObj);
									if (subStart != null && passedConnectors.add(subStart))
										subStart.onEnergyPassthrough((int) (r - r * intermediaryLoss));
									if (subEnd != null && passedConnectors.add(subEnd))
										subEnd.onEnergyPassthrough((int) (r - r * intermediaryLoss));
								}
							}
						}

						received += r;
						powerLeft -= r;
						if (powerLeft <= 0)
							break;
					}
				}
			}
		}
		return received;
	}

	public int getMaxInput()
	{
		return connectorInputValues[0];
	}

	public int getMaxOutput()
	{
		return connectorInputValues[0];
	}

	@Override
	@Optional.Method(modid = "IC2")
	public boolean acceptsEnergyFrom(TileEntity emitter, ForgeDirection direction)
	{
		return Lib.IC2 && this.canConnectEnergy(direction);
	}

	@Override
	@Optional.Method(modid = "IC2")
	public double getDemandedEnergy()
	{
		return ModCompatability.convertRFtoEU(this.getMaxInput() - this.energyStored, this.getIC2Tier());
	}

	@Override
	@Optional.Method(modid = "IC2")
	public int getSinkTier()
	{
		return this.getIC2Tier();
	}

	int getIC2Tier()
	{
		return this.canTakeHV() ? 3 : this.canTakeMV() ? 2 : 1;
	}

	@Override
	@Optional.Method(modid = "IC2")
	public double injectEnergy(ForgeDirection directionFrom, double amount, double voltage)
	{
		int rf = ModCompatability.convertEUtoRF(amount);
		int r = Math.min(this.getMaxInput() - this.energyStored, rf);
		this.energyStored += r;
		double eu = ModCompatability.convertRFtoEU(r, this.getIC2Tier());
		return amount - eu;
	}
}