package blusunrize.immersiveengineering.common.blocks.metal;

import blusunrize.immersiveengineering.api.ComparableItemStack;
import blusunrize.immersiveengineering.api.crafting.MetalPressRecipe;
import blusunrize.immersiveengineering.common.Config;
import blusunrize.immersiveengineering.common.IEContent;
import blusunrize.immersiveengineering.common.blocks.multiblocks.MultiblockMetalPress;
import blusunrize.immersiveengineering.common.util.Utils;
import cofh.api.energy.EnergyStorage;
import cofh.api.energy.IEnergyReceiver;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.oredict.OreDictionary;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map.Entry;

public class TileEntityMetalPress extends TileEntityMultiblockPart implements ISidedInventory, IEnergyReceiver
{
	public int facing = 2;
	public EnergyStorage energyStorage = new EnergyStorage(16000);
	public ItemStack[] inventory = new ItemStack[3];
	public MetalPressRecipe[] curRecipes = new MetalPressRecipe[3];
	public int[] process = new int[3];
	public ItemStack mold = null;
	public boolean active;
	public static final int MAX_PROCESS = 120;
	public int stopped = -1;
	private int stoppedReqSize = -1;
	public static HashMap<ComparableItemStack, Integer> minSizePerMold;

	@Override
	public TileEntityMetalPress master()
	{
		if (this.offset[0] == 0 && this.offset[1] == 0 && this.offset[2] == 0)
			return null;
		TileEntity te = this.worldObj.getTileEntity(this.xCoord - this.offset[0], this.yCoord - this.offset[1], this.zCoord - this.offset[2]);
		return te instanceof TileEntityMetalPress ? (TileEntityMetalPress) te : null;
	}

	@Override
	public ItemStack getOriginalBlock()
	{
		if (this.pos < 0)
			return null;
		ItemStack s = null;
		try
		{
			s = MultiblockMetalPress.instance.getStructureManual()[this.pos / 3][this.pos % 3][0];
		}
		catch (Exception e)
		{
			e.printStackTrace();
		}
		return s != null ? s.copy() : null;
	}

	@Override
	public void updateEntity()
	{
		if (!this.formed || this.pos != 4)
			return;
		if (this.worldObj.isRemote)
		{
			if (!this.active)
				return;
			for (int i = 0; i < this.process.length; i++)
			{
				if (this.process[i] >= 0 && this.stopped != i)
				{
					this.process[i]++;
					if (this.process[i] > MAX_PROCESS)
					{
						this.inventory[i] = null;
						this.process[i] = -1;
					}
				}
			}
			return;
		}

		boolean update = false;
		for (int i = 0; i < this.inventory.length; i++)
		{
			if (this.stopped != i && this.inventory[i] != null)
			{
				if (this.process[i] >= MAX_PROCESS)
				{
					ItemStack output = this.inventory[i].copy();
					TileEntity inventoryTile = this.worldObj.getTileEntity(this.xCoord + (this.facing == 4 ? -2 : this.facing == 5 ? 2 : 0), this.yCoord, this.zCoord + (this.facing == 2 ? -2 : this.facing == 3 ? 2 : 0));
					if (inventoryTile instanceof IInventory)
						output = Utils.insertStackIntoInventory((IInventory) inventoryTile, output, ForgeDirection.OPPOSITES[this.facing]);
					if (output != null)
					{
						ForgeDirection fd = ForgeDirection.getOrientation(this.facing);
						EntityItem ei = new EntityItem(this.worldObj, this.xCoord + .5 + (this.facing == 4 ? -2 : this.facing == 5 ? 2 : 0), this.yCoord, this.zCoord + .5 + (this.facing == 2 ? -2 : this.facing == 3 ? 2 : 0), output.copy());
						ei.motionX = 0.075F * fd.offsetX;
						ei.motionY = 0.025000000372529D;
						ei.motionZ = 0.075F * fd.offsetZ;
						this.worldObj.spawnEntityInWorld(ei);
					}
					this.curRecipes[i] = null;
					this.process[i] = -1;
					this.inventory[i] = null;
					update = true;
				}
				if (this.curRecipes[i] == null)
					this.curRecipes[i] = MetalPressRecipe.findRecipe(this.mold, this.inventory[i], true);

				int perTick = this.curRecipes[i] != null ? this.curRecipes[i].energy / MAX_PROCESS : 0;
				if ((perTick == 0 || this.energyStorage.extractEnergy(perTick, true) == perTick) && this.process[i] >= 0)
				{
					this.energyStorage.extractEnergy(perTick, false);
					if (this.process[i]++ == 60 && this.curRecipes[i] != null)
					{
						this.inventory[i] = this.curRecipes[i].output.copy();
						update = true;
					}
					else if (this.process[i] == 61 && this.mold != null && this.inventory[i].getItem() == Item.getItemFromBlock(Blocks.tnt))
					{
						this.worldObj.createExplosion(null, this.xCoord, this.yCoord, this.zCoord, 5, false);
						this.inventory[i] = null;
						this.process[i] = -1;
						update = true;
					}
					if (!this.active)
					{
						this.active = true;
						update = true;
					}
				}
				else if (this.active)
				{
					this.active = false;
					update = true;
				}
			}
			else if (this.stopped == i)
			{
				if (this.stoppedReqSize < 0)
				{
					MetalPressRecipe recipe = MetalPressRecipe.findRecipe(this.mold, this.inventory[i], false);
					if (recipe != null)
						this.stoppedReqSize = recipe.inputSize;
					else
					{
						this.stopped = -1;
						update = true;
						continue;
					}
				}
				if (this.stoppedReqSize <= this.inventory[i].stackSize)
					this.stopped = -1;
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
		TileEntityMetalPress master = this.master();
		if (master != null)
			return master.getNextProcessID();
		int lowestProcess = Integer.MAX_VALUE;
		for (int i = 0; i < this.inventory.length; i++)
		{
			if (this.inventory[i] == null)
			{
				if (lowestProcess == Integer.MAX_VALUE)
				{
					lowestProcess = 200;
					for (int j = 0; j < this.inventory.length; j++)
					{
						if (this.inventory[j] != null && this.process[j] < lowestProcess && this.process[j] >= 0)
							lowestProcess = this.process[j];
					}
				}
				if (lowestProcess > 40)
					return i;
				return -1;
			}
		}
		return -1;
	}

	@Override
	public void readCustomNBT(NBTTagCompound nbt, boolean descPacket)
	{
		super.readCustomNBT(nbt, descPacket);
		this.facing = nbt.getInteger("facing");
		int[] processTmp = nbt.getIntArray("process");
		this.inventory = Utils.readInventory(nbt.getTagList("inventory", 10), 3);
		for (int i = 0; i < processTmp.length; i++)
		{
			if (this.process[i] < 0 ^ processTmp[i] < 0 || !descPacket)
				this.process[i] = processTmp[i];
		}
		this.energyStorage.readFromNBT(nbt);
		this.mold = ItemStack.loadItemStackFromNBT(nbt.getCompoundTag("mold"));
		if (descPacket)
			this.active = nbt.getBoolean("active");
		if (nbt.hasKey("stoppedSlot"))
			this.stopped = nbt.getInteger("stoppedSlot");
	}

	@Override
	public void writeCustomNBT(NBTTagCompound nbt, boolean descPacket)
	{
		super.writeCustomNBT(nbt, descPacket);
		nbt.setInteger("facing", this.facing);
		nbt.setIntArray("process", this.process);
		this.energyStorage.writeToNBT(nbt);
		nbt.setTag("inventory", Utils.writeInventory(this.inventory));
		if (this.mold != null)
			nbt.setTag("mold", this.mold.writeToNBT(new NBTTagCompound()));
		if (descPacket)
			nbt.setBoolean("active", this.active);
		nbt.setInteger("stoppedSlot", this.stopped);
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
		if (!this.formed)
			return AxisAlignedBB.getBoundingBox(this.xCoord, this.yCoord, this.zCoord, this.xCoord, this.yCoord, this.zCoord);
		if (this.renderAABB == null)
			if (this.pos == 4)
				this.renderAABB = AxisAlignedBB.getBoundingBox(this.xCoord - 1, this.yCoord - 1, this.zCoord - 1, this.xCoord + 2, this.yCoord + 2, this.zCoord + 2);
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
		if (this.pos < 3)
			return new float[] { 0, 0, 0, 1, 1, 1 };

		float xMin = 0;
		float yMin = 0;
		float zMin = 0;
		float xMax = 1;
		float yMax = 1;
		float zMax = 1;

		if (this.pos % 3 == 0 || this.pos % 3 == 2)
			yMax = .125f;

		return new float[] { xMin, yMin, zMin, xMax, yMax, zMax };
	}

	@Override
	public void invalidate()
	{
		super.invalidate();

		if (!this.worldObj.isRemote && this.pos == 4 && this.mold != null)
		{
			EntityItem moldDrop = new EntityItem(this.worldObj, this.xCoord + .5, this.yCoord + .5, this.zCoord + .5, this.mold);
			this.worldObj.spawnEntityInWorld(moldDrop);
		}

		if (this.formed && !this.worldObj.isRemote)
		{
			int f = this.facing;
			TileEntity master = this.master();
			if (master == null)
				master = this;

			int startX = master.xCoord;
			int startY = master.yCoord;
			int startZ = master.zCoord;

			for (int yy = -1; yy <= 1; yy++)
			{
				for (int l = -1; l <= 1; l++)
				{
					int xx = f > 3 ? l : 0;
					int zz = f < 4 ? l : 0;
					ItemStack s = null;
					TileEntity te = this.worldObj.getTileEntity(startX + xx, startY + yy, startZ + zz);
					if (te instanceof TileEntityMetalPress)
					{
						s = ((TileEntityMetalPress) te).getOriginalBlock();
						((TileEntityMetalPress) te).formed = false;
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
							int meta = s.getItemDamage();
							this.worldObj.setBlock(startX + xx, startY + yy, startZ + zz, Block.getBlockFromItem(s.getItem()), meta, 0x3);
						}
						TileEntity tile = this.worldObj.getTileEntity(startX + xx, startY + yy, startZ + zz);
						if (tile instanceof TileEntityConveyorBelt)
							((TileEntityConveyorBelt) tile).facing = ForgeDirection.OPPOSITES[f];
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
		TileEntityMetalPress master = this.master();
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
		TileEntityMetalPress master = this.master();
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
		TileEntityMetalPress master = this.master();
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
		if (!this.formed)
			return;
		TileEntityMetalPress master = this.master();
		if (master != null)
		{
			master.setInventorySlotContents(slot, stack);
			return;
		}
		int stackLimit = this.getInventoryStackLimit();
		this.inventory[slot] = stack;
		this.process[slot] = stack != null ? 0 : -1;
		if (stack != null && stack.stackSize > stackLimit)
			stack.stackSize = stackLimit;
		MetalPressRecipe recipe = MetalPressRecipe.findRecipe(this.mold, stack, false);
		if (recipe != null && recipe.inputSize > this.inventory[slot].stackSize)
		{
			this.stopped = slot;
			this.stoppedReqSize = recipe.inputSize;
		}
		this.markDirty();
		this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
	}

	@Override
	public String getInventoryName()
	{
		return "IEMetalPress";
	}

	@Override
	public boolean hasCustomInventoryName()
	{
		return false;
	}

	@Override
	public int getInventoryStackLimit()
	{
		TileEntityMetalPress master = this.master();
		if (master != null)
			return master.getInventoryStackLimit();
		if (this.stopped >= 0)
		{
			//some stack is waiting for more items to be able to process
			ItemStack input = this.inventory[this.stopped];
			MetalPressRecipe recipe = MetalPressRecipe.findRecipe(this.mold, input, false);
			if (recipe != null)
				return recipe.inputSize;
			this.stopped = -1;
			this.stoppedReqSize = -1;
		}
		if (minSizePerMold == null || minSizePerMold.isEmpty())
		{
			minSizePerMold = new HashMap<>(MetalPressRecipe.recipeList.size());
			for (Entry<ComparableItemStack, Collection<MetalPressRecipe>> r : MetalPressRecipe.recipeList.asMap().entrySet())
			{
				int min = Integer.MAX_VALUE;
				for (MetalPressRecipe p : r.getValue())
				{
					if (p.inputSize < min)
						min = p.inputSize;
				}
				minSizePerMold.put(r.getKey(), min);
			}
		}
		if (this.mold == null)
			return 1;
		ComparableItemStack compStack = new ComparableItemStack(this.mold);
		return minSizePerMold.getOrDefault(compStack, 1);
	}

	@Override
	public boolean isUseableByPlayer(EntityPlayer player)
	{
		return this.worldObj.getTileEntity(this.xCoord, this.yCoord, this.zCoord) == this && this.formed && player.getDistanceSq(this.xCoord + .5D, this.yCoord + .5D, this.zCoord + .5D) <= 64;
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
		TileEntityMetalPress master = this.master();
		if (master != null)
			return master.isItemValidForSlot(slot, stack);
		if (this.mold != null)
			return this.inventory[slot] == null || OreDictionary.itemMatches(stack, this.inventory[slot], true);
		return true;
	}

	@Override
	public int[] getAccessibleSlotsFromSide(int side)
	{
		if (!this.formed)
			return new int[0];
		if (this.pos == 3)
		{
			TileEntityMetalPress master = this.master();
			if (master.stopped >= 0)
				return new int[] { master.stopped };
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
			return false;
		if (this.pos == 3 && side == ForgeDirection.OPPOSITES[this.facing])
		{
			if (!this.isItemValidForSlot(slot, stack))
				return false;
			TileEntityMetalPress master = this.master();
			if (master.inventory[slot] == null)
				return stack.stackSize <= master.getInventoryStackLimit();
			return master.inventory[slot].stackSize + stack.stackSize <= master.getInventoryStackLimit();
		}
		return false;
	}

	@Override
	public boolean canExtractItem(int slot, ItemStack stack, int side)
	{
		return false;
	}

	@Override
	public boolean canConnectEnergy(ForgeDirection from)
	{
		return this.formed && this.pos == 7 && from == ForgeDirection.UP;
	}

	@Override
	public int receiveEnergy(ForgeDirection from, int maxReceive, boolean simulate)
	{
		if (this.formed && this.pos == 7 && from == ForgeDirection.UP)
		{
			TileEntityMetalPress master = this.master();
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
		TileEntityMetalPress master = this.master();
		if (master != null)
			return master.energyStorage.getEnergyStored();
		return this.energyStorage.getEnergyStored();
	}

	@Override
	public int getMaxEnergyStored(ForgeDirection from)
	{
		TileEntityMetalPress master = this.master();
		if (master != null)
			return master.energyStorage.getMaxEnergyStored();
		return this.energyStorage.getMaxEnergyStored();
	}
}