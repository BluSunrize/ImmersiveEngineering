package blusunrize.immersiveengineering.common.blocks.metal;

import blusunrize.immersiveengineering.api.crafting.BottlingMachineRecipe;
import blusunrize.immersiveengineering.common.Config;
import blusunrize.immersiveengineering.common.IEContent;
import blusunrize.immersiveengineering.common.blocks.multiblocks.MultiblockBottlingMachine;
import blusunrize.immersiveengineering.common.util.Utils;
import cofh.api.energy.EnergyStorage;
import cofh.api.energy.IEnergyReceiver;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.*;
import net.minecraftforge.oredict.OreDictionary;

public class TileEntityBottlingMachine extends TileEntityMultiblockPart
		implements ISidedInventory, IEnergyReceiver, IFluidHandler
{
	public int facing = 2;
	public EnergyStorage energyStorage = new EnergyStorage(16000);
	public ItemStack[] inventory = new ItemStack[5];
	public int[] process = new int[5];
	public FluidTank tank = new FluidTank(32000);
	public ItemStack[] predictedOutput = new ItemStack[5];
	public boolean computerControlled = false;
	public boolean computerOn = false;

	@Override
	public TileEntityBottlingMachine master()
	{
		if (this.offset[0] == 0 && this.offset[1] == 0 && this.offset[2] == 0)
			return null;
		TileEntity te = this.worldObj.getTileEntity(this.xCoord - this.offset[0], this.yCoord - this.offset[1], this.zCoord - this.offset[2]);
		return te instanceof TileEntityBottlingMachine ? (TileEntityBottlingMachine) te : null;
	}

	@Override
	public ItemStack getOriginalBlock()
	{
		if (this.pos < 0)
			return null;
		ItemStack s = MultiblockBottlingMachine.instance.getStructureManual()[this.pos / 6][1 - this.pos % 6 / 3][this.pos % 3];
		return s != null ? s.copy() : null;
	}

	@Override
	public void updateEntity()
	{
		if (!this.formed || this.pos != 4)
			return;

		if (this.worldObj.isRemote || this.computerControlled && !this.computerOn)
			return;
		boolean update = false;
		int consumed = Config.getInt("bottlingMachine_consumption");
		for (int i = 0; i < this.inventory.length; i++)
		{
			if (this.inventory[i] != null)
			{
				if (this.energyStorage.extractEnergy(consumed, true) == consumed)
				{
					this.energyStorage.extractEnergy(consumed, false);
					if (this.process[i]++ <= 72)
					{
						ItemStack filled = this.getFilledItem(this.inventory[i], false);
						if (this.predictedOutput[i] == null || !OreDictionary.itemMatches(filled, this.predictedOutput[i], true))
							this.predictedOutput[i] = filled;
						if (this.process[i] == 1)
							update = true;
						if (filled != null && this.process[i] > 72)
							this.inventory[i] = this.getFilledItem(this.inventory[i], true).copy();
					}
				}
				if (this.process[i] > 120)
				{
					ItemStack output = this.inventory[i].copy();
					TileEntity invOutput = this.worldObj.getTileEntity(this.xCoord + (this.facing == 4 ? 1 : this.facing == 5 ? -1 : (this.mirrored ? -1 : 1) * (this.facing == 3 ? 1 : -1)), this.yCoord + 1, this.zCoord + (this.facing == 2 ? 1 : this.facing == 3 ? -1 : (this.mirrored ? -1 : 1) * (this.facing == 4 ? 1 : -1)));
					if (invOutput instanceof ISidedInventory && ((ISidedInventory) invOutput).getAccessibleSlotsFromSide(this.facing).length > 0 || invOutput instanceof IInventory && ((IInventory) invOutput).getSizeInventory() > 0)
						output = Utils.insertStackIntoInventory((IInventory) invOutput, output, this.facing);

					if (output != null)
					{
						ForgeDirection fd = ForgeDirection.getOrientation(this.facing);
						EntityItem ei = new EntityItem(this.worldObj, this.xCoord + .5 + (this.facing == 4 ? 1 : this.facing == 5 ? -1 : (this.mirrored ? -1 : 1) * (this.facing == 3 ? 1 : -1)), this.yCoord + 1 + .25, this.zCoord + .5 + (this.facing == 2 ? 1 : this.facing == 3 ? -1 : (this.mirrored ? -1 : 1) * (this.facing == 4 ? 1 : -1)), output.copy());
						ei.motionX = 0.075F * fd.offsetX;
						ei.motionY = 0.025000000372529D;
						ei.motionZ = 0.075F * fd.offsetZ;
						this.worldObj.spawnEntityInWorld(ei);
					}
					this.process[i] = -1;
					this.inventory[i] = null;
					this.predictedOutput[i] = null;
					update = true;
				}
			}
		}

		if (update)
		{
			this.markDirty();
			this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
		}
	}

	public int getNextProcessID()
	{
		TileEntityBottlingMachine master = this.master();
		if (master != null)
			return master.getNextProcessID();
		for (int i = 0; i < this.inventory.length; i++)
		{
			if (this.inventory[i] == null)
			{
				int lowestProcess = 200;
				for (int j = 0; j < this.inventory.length; j++)
				{
					if (this.inventory[j] != null && this.process[j] < lowestProcess)
						lowestProcess = this.process[j];
				}
				if (lowestProcess == 200 || lowestProcess > 24)
					return i;
				return -1;

			}
		}
		return -1;
	}

	public ItemStack getFilledItem(ItemStack empty, boolean drainTank)
	{
		if (empty == null || this.tank.getFluid() == null)
			return null;
		BottlingMachineRecipe recipe = BottlingMachineRecipe.findRecipe(empty, this.tank.getFluid());
		if (recipe != null && recipe.output != null)
		{
			if (drainTank)
				this.tank.drain(recipe.fluidInput.amount, true);
			return recipe.output;
		}

		ItemStack filled = FluidContainerRegistry.fillFluidContainer(new FluidStack(this.tank.getFluid(), Integer.MAX_VALUE), empty);
		FluidStack fs = FluidContainerRegistry.getFluidForFilledItem(filled);
		if (filled != null && fs.amount <= this.tank.getFluidAmount())
		{
			if (drainTank)
				this.tank.drain(fs.amount, true);
			return filled;
		}

		if (empty.getItem() instanceof IFluidContainerItem)
		{
			int accepted = ((IFluidContainerItem) empty.getItem()).fill(empty, this.tank.getFluid(), false);
			if (accepted > 0)
			{
				filled = empty.copy();
				((IFluidContainerItem) filled.getItem()).fill(filled, new FluidStack(this.tank.getFluid(), accepted), true);
				if (drainTank)
					this.tank.drain(accepted, true);
				return filled;
			}
		}
		return null;
	}

	@Override
	public void readCustomNBT(NBTTagCompound nbt, boolean descPacket)
	{
		super.readCustomNBT(nbt, descPacket);
		this.facing = nbt.getInteger("facing");
		this.energyStorage.readFromNBT(nbt);

		this.tank.readFromNBT(nbt.getCompoundTag("tank"));

		this.inventory = Utils.readInventory(nbt.getTagList("inventory", 10), 5);
		this.predictedOutput = Utils.readInventory(nbt.getTagList("predictedOutput", 10), 5);
		this.process = nbt.getIntArray("process");
	}

	@Override
	public void writeCustomNBT(NBTTagCompound nbt, boolean descPacket)
	{
		super.writeCustomNBT(nbt, descPacket);
		nbt.setInteger("facing", this.facing);
		this.energyStorage.writeToNBT(nbt);

		NBTTagCompound tankTag = this.tank.writeToNBT(new NBTTagCompound());
		nbt.setTag("tank", tankTag);

		nbt.setTag("inventory", Utils.writeInventory(this.inventory));

		nbt.setTag("predictedOutput", Utils.writeInventory(this.predictedOutput));

		nbt.setIntArray("process", this.process);
	}

	@Override
	public boolean receiveClientEvent(int id, int arg)
	{
		return false;
	}

	@SideOnly(Side.CLIENT)
	private AxisAlignedBB renderAABB;

	@Override
	@SideOnly(Side.CLIENT)
	public AxisAlignedBB getRenderBoundingBox()
	{
		if (this.renderAABB == null)
			if (this.pos == 4)
				this.renderAABB = AxisAlignedBB.getBoundingBox(this.xCoord - 1, this.yCoord, this.zCoord - 1, this.xCoord + 2, this.yCoord + 2, this.zCoord + 2);
			else
				this.renderAABB = AxisAlignedBB.getBoundingBox(this.xCoord, this.yCoord, this.zCoord, this.xCoord, this.yCoord, this.zCoord);
		return this.renderAABB;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public double getMaxRenderDistanceSquared()
	{
		return super.getMaxRenderDistanceSquared() * Config.getDouble("increasedTileRenderdistance");
	}

	@Override
	public float[] getBlockBounds()
	{
		if (this.pos < 6)
			return new float[] { 0, 0, 0, 1, 1, 1 };
		if (this.pos == 10)
			return new float[] { this.facing < 4 ? -.0625f : 0, 0, this.facing > 3 ? -.0625f : 0, this.facing < 4 ? 1.0625f : 1, 1, this.facing > 3 ? 1.0625f : 1 };

		float xMin = 0;
		float yMin = 0;
		float zMin = 0;
		float xMax = 1;
		float yMax = 1;
		float zMax = 1;
		int ff = this.mirrored ? ForgeDirection.OPPOSITES[this.facing] : this.facing;

		if (this.pos % 6 < 3)
		{
			xMin = this.facing == 4 ? .5625f : 0;
			zMin = this.facing == 2 ? .5625f : 0;
			xMax = this.facing == 5 ? .4375f : 1;
			zMax = this.facing == 3 ? .4375f : 1;
		}
		if (this.pos % 3 == 0 && ff == 4 || this.pos % 3 == 2 && ff == 5)
			zMin = .4375f;
		else if (this.pos % 3 == 0 && ff == 5 || this.pos % 3 == 2 && ff == 4)
			zMax = .5625f;
		else if (this.pos % 3 == 0 && ff == 3 || this.pos % 3 == 2 && ff == 2)
			xMin = .4375f;
		else if (this.pos % 3 == 0 && ff == 2 || this.pos % 3 == 2 && ff == 3)
			xMax = .5625f;

		return new float[] { xMin, yMin, zMin, xMax, yMax, zMax };
	}

	@Override
	public void invalidate()
	{
		super.invalidate();

		if (this.formed && !this.worldObj.isRemote)
		{
			int f = this.facing;
			TileEntity master = this.master();
			if (master == null)
				master = this;

			int startX = master.xCoord;
			int startY = master.yCoord;
			int startZ = master.zCoord;

			for (int yy = 0; yy <= 1; yy++)
			{
				for (int zz = f == 3 ? 0 : -1; zz <= (f == 2 ? 0 : 1); zz++)
				{
					for (int xx = f == 5 ? 0 : -1; xx <= (f == 4 ? 0 : 1); xx++)
					{
						ItemStack s = null;
						int prevPos = 0;
						TileEntity te = this.worldObj.getTileEntity(startX + xx, startY + yy, startZ + zz);
						if (te instanceof TileEntityBottlingMachine)
						{
							s = ((TileEntityBottlingMachine) te).getOriginalBlock();
							prevPos = ((TileEntityBottlingMachine) te).pos;
							((TileEntityBottlingMachine) te).formed = false;
						}
						if (startX + xx == this.xCoord && startY + yy == this.yCoord && startZ + zz == this.zCoord)
							s = this.getOriginalBlock();
						if (s != null && Block.getBlockFromItem(s.getItem()) != null)
						{
							if (startX + xx == this.xCoord && startY + yy == this.yCoord && startZ + zz == this.zCoord)
								this.worldObj.spawnEntityInWorld(new EntityItem(this.worldObj, this.xCoord + .5, this.yCoord + .5, this.zCoord + .5, s));
							else
							{
								if (Block.getBlockFromItem(s.getItem()) == IEContent.blockMetalMultiblocks)
									this.worldObj.setBlockToAir(startX + xx, startY + yy, startZ + zz);
								this.worldObj.setBlock(startX + xx, startY + yy, startZ + zz, Block.getBlockFromItem(s.getItem()), s.getItemDamage(), 0x3);
							}
							TileEntity tile = this.worldObj.getTileEntity(startX + xx, startY + yy, startZ + zz);
							if (tile instanceof TileEntityConveyorBelt)
							{
								int l = prevPos % 6 / 3;
								int w = prevPos % 3;
								int fExpected = l == 1 ? w == 0 ? ForgeDirection.OPPOSITES[this.facing] : this.facing : w < 2 ? ForgeDirection.ROTATION_MATRIX[this.mirrored ? 0 : 1][this.facing] : this.facing;
								((TileEntityConveyorBelt) tile).facing = fExpected;
							}
						}
					}
				}
			}
		}
	}

	@Override
	public int getSizeInventory()
	{
		if (!this.formed)
			return 0;
		return this.inventory.length;
	}

	@Override
	public ItemStack getStackInSlot(int slot)
	{
		if (!this.formed)
			return null;
		TileEntityBottlingMachine master = this.master();
		if (master != null)
			return master.getStackInSlot(slot);
		if (slot < this.inventory.length)
			return this.inventory[slot];
		return null;
	}

	@Override
	public ItemStack decrStackSize(int slot, int amount)
	{
		if (!this.formed)
			return null;
		TileEntityBottlingMachine master = this.master();
		if (master != null)
			return master.decrStackSize(slot, amount);
		ItemStack stack = this.getStackInSlot(slot);
		if (stack != null)
			if (stack.stackSize <= amount)
				this.setInventorySlotContents(slot, null);
			else
			{
				stack = stack.splitStack(amount);
				if (stack.stackSize == 0)
					this.setInventorySlotContents(slot, null);
			}
		this.markDirty();
		return stack;
	}

	@Override
	public ItemStack getStackInSlotOnClosing(int slot)
	{
		if (!this.formed)
			return null;
		TileEntityBottlingMachine master = this.master();
		if (master != null)
			return master.getStackInSlotOnClosing(slot);
		ItemStack stack = this.getStackInSlot(slot);
		if (stack != null)
			this.setInventorySlotContents(slot, null);
		return stack;
	}

	@Override
	public void setInventorySlotContents(int slot, ItemStack stack)
	{
		if (!this.formed || this.worldObj.isRemote)
			return;
		TileEntityBottlingMachine master = this.master();
		if (master != null)
		{
			master.setInventorySlotContents(slot, stack);
			return;
		}
		this.inventory[slot] = stack;
		if (stack != null && stack.stackSize > this.getInventoryStackLimit())
			stack.stackSize = this.getInventoryStackLimit();
		this.markDirty();
		this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
	}

	@Override
	public String getInventoryName()
	{
		return "IEBottlingMachine";
	}

	@Override
	public boolean hasCustomInventoryName()
	{
		return false;
	}

	@Override
	public int getInventoryStackLimit()
	{
		return 1;
	}

	@Override
	public boolean isUseableByPlayer(EntityPlayer p_70300_1_)
	{
		return true;
	}

	@Override
	public void openInventory()
	{
	}

	@Override
	public void closeInventory()
	{
	}

	@Override
	public boolean isItemValidForSlot(int slot, ItemStack stack)
	{
		if (!this.formed || stack == null)
			return false;
		TileEntityBottlingMachine master = this.master();
		if (master != null)
			return master.isItemValidForSlot(slot, stack);
		return true;//this.getFilledItem(stack, false)!=null;
	}

	@Override
	public int[] getAccessibleSlotsFromSide(int side)
	{
		if (!this.formed)
			return new int[0];
		if (this.pos == 9)
		{
			int next = this.getNextProcessID();
			if (next == -1)
				return new int[0];
			return new int[] { next };
		}
		return new int[0];
	}

	@Override
	public boolean canInsertItem(int slot, ItemStack stack, int side)
	{
		if (!this.formed)
			return true;
		TileEntityBottlingMachine master = this.master();
		if (master != null)
			return master.canInsertItem(slot, stack, side);
		return this.isItemValidForSlot(slot, stack);
	}

	@Override
	public boolean canExtractItem(int slot, ItemStack stack, int side)
	{
		return false;
	}

	@Override
	public boolean canConnectEnergy(ForgeDirection from)
	{
		return this.formed && this.pos == 10 && from == ForgeDirection.UP;
	}

	@Override
	public int receiveEnergy(ForgeDirection from, int maxReceive, boolean simulate)
	{
		if (this.formed && this.pos == 10 && from == ForgeDirection.UP)
		{
			TileEntityBottlingMachine master = this.master();
			if (master == null)
				return 0;

			int rec = master.energyStorage.receiveEnergy(maxReceive, simulate);

			// TODO gamerforEA code start
			if (rec > 0)
				// TODO gamerforEA code end
				master.markDirty();

			if (rec > 0)
				this.worldObj.markBlockForUpdate(master.xCoord, master.yCoord, master.zCoord);
			return rec;
		}
		return 0;
	}

	@Override
	public int getEnergyStored(ForgeDirection from)
	{
		TileEntityBottlingMachine master = this.master();
		if (master != null)
			return master.energyStorage.getEnergyStored();
		return this.energyStorage.getEnergyStored();
	}

	@Override
	public int getMaxEnergyStored(ForgeDirection from)
	{
		TileEntityBottlingMachine master = this.master();
		if (master != null)
			return master.energyStorage.getMaxEnergyStored();
		return this.energyStorage.getMaxEnergyStored();
	}

	@Override
	public int fill(ForgeDirection from, FluidStack resource, boolean doFill)
	{
		if (resource == null)
			return 0;
		TileEntityBottlingMachine master = this.master();
		if (master != null && this.canFill(from, resource.getFluid()))
			return master.fill(from, resource, doFill);
		int fill = this.tank.fill(resource, doFill);
		if (fill > 0)
		{
			this.markDirty();
			this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
		}
		return fill < 0 ? 0 : fill;
	}

	@Override
	public FluidStack drain(ForgeDirection from, FluidStack resource, boolean doDrain)
	{
		return null;
	}

	@Override
	public FluidStack drain(ForgeDirection from, int maxDrain, boolean doDrain)
	{
		return null;
	}

	@Override
	public boolean canFill(ForgeDirection from, Fluid fluid)
	{
		return this.formed && this.pos == 4 && from == ForgeDirection.getOrientation(this.facing).getOpposite();
	}

	@Override
	public boolean canDrain(ForgeDirection from, Fluid fluid)
	{
		return false;
	}

	@Override
	public FluidTankInfo[] getTankInfo(ForgeDirection from)
	{
		if (this.pos == 4 && from == ForgeDirection.getOrientation(this.facing).getOpposite())
		{
			TileEntityBottlingMachine master = this.master();
			return new FluidTankInfo[] { master != null ? master.tank.getInfo() : this.tank.getInfo() };
		}
		return new FluidTankInfo[0];
	}

	//For computer support. These methods DON'T check whether they are running for the master tile entity
	public int getEmptyCannister(int id) throws IllegalArgumentException
	{
		int currId = -1;
		int currVal = 0;
		while (id >= 0)
		{
			int min = Integer.MAX_VALUE;
			int minId = -1;
			for (int i = 0; i < 5; i++)
			{
				if (this.process[i] < min && this.process[i] > currVal)
				{
					min = this.process[i];
					minId = i;
				}
			}
			if (min > 72)
				throw new IllegalArgumentException("Not enough empty cannisters found");
			currId = minId;
			currVal = min;
			id--;
		}
		return currId;
	}

	public int getEmptyCount()
	{
		int count = 0;
		for (int i = 0; i < 5; i++)
		{
			if (this.process[i] > -1 && this.process[i] <= 72)
				count++;
		}
		return count;
	}

	public int getFilledCannister(int id) throws IllegalArgumentException
	{
		int currId = -1;
		int currVal = 72;
		while (id >= 0)
		{
			int min = Integer.MAX_VALUE;
			int minId = -1;
			for (int i = 0; i < 5; i++)
			{
				if (this.process[i] < min && this.process[i] > currVal)
				{
					min = this.process[i];
					minId = i;
				}
			}
			if (minId < 0)
				throw new IllegalArgumentException("Not enough filled cannisters found");
			currId = minId;
			currVal = min;
			id--;
		}
		return currId;
	}

	public int getFilledCount()
	{
		int count = 0;
		for (int i = 0; i < 5; i++)
		{
			if (this.process[i] > 72)
				count++;
		}
		return count;
	}

}