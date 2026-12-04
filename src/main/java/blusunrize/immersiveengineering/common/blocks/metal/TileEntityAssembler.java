package blusunrize.immersiveengineering.common.blocks.metal;

import blusunrize.immersiveengineering.common.Config;
import blusunrize.immersiveengineering.common.IEContent;
import blusunrize.immersiveengineering.common.blocks.multiblocks.MultiblockAssembler;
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
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.*;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

import java.util.ArrayList;
import java.util.Iterator;

public class TileEntityAssembler extends TileEntityMultiblockPart
		implements ISidedInventory, IEnergyReceiver, IFluidHandler
{
	public int facing = 2;
	public EnergyStorage energyStorage = new EnergyStorage(16000);
	public ItemStack[] inventory = new ItemStack[18 + 3];
	public CrafterPatternInventory[] patterns = { new CrafterPatternInventory(this), new CrafterPatternInventory(this), new CrafterPatternInventory(this) };
	public FluidTank[] tanks = { new FluidTank(8000), new FluidTank(8000), new FluidTank(8000) };
	public boolean computerControlled = false;
	public boolean[] computerOn = new boolean[3];

	@Override
	public TileEntityAssembler master()
	{
		if (this.offset[0] == 0 && this.offset[1] == 0 && this.offset[2] == 0)
			return null;
		TileEntity te = this.worldObj.getTileEntity(this.xCoord - this.offset[0], this.yCoord - this.offset[1], this.zCoord - this.offset[2]);
		return te instanceof TileEntityAssembler ? (TileEntityAssembler) te : null;
	}

	@Override
	public ItemStack getOriginalBlock()
	{
		if (this.pos < 0)
			return null;
		ItemStack s = MultiblockAssembler.instance.getStructureManual()[this.pos / 9][this.pos % 9 / 3][this.pos % 3];
		return s != null ? s.copy() : null;
	}

	@Override
	public void updateEntity()
	{
		if (!this.formed || this.pos != 13)
			return;

		if (this.worldObj.isRemote || this.worldObj.getTotalWorldTime() % 16 != ((this.xCoord ^ this.zCoord) & 15))
			return;

		boolean update = false;
		ItemStack[][] outputBuffer = new ItemStack[this.patterns.length][0];
		for (int p = 0; p < this.patterns.length; p++)
		{
			if (this.computerControlled && !this.computerOn[p])
				continue;
			CrafterPatternInventory pattern = this.patterns[p];
			if (pattern.inv[9] != null && this.canOutput(pattern.inv[9], p))
			{
				ItemStack output = pattern.inv[9].copy();
				ArrayList<ItemStack> queryList = new ArrayList();//List of all available inputs in the inventory
				for (ItemStack[] bufferedStacks : outputBuffer)
				{
					for (ItemStack stack : bufferedStacks)
					{
						if (stack != null)
							queryList.add(stack.copy());
					}
				}
				for (ItemStack stack : this.inventory)
				{
					if (stack != null)
						queryList.add(stack.copy());
				}

				int consumed = Config.getInt("assembler_consumption");
				if (this.hasIngredients(pattern, queryList) && this.energyStorage.extractEnergy(consumed, true) == consumed)
				{
					this.energyStorage.extractEnergy(consumed, false);
					ArrayList<ItemStack> outputList = new ArrayList<>();//List of all outputs for the current recipe. This includes discarded containers
					outputList.add(output);

					Object[] oreInputs = null;
					ArrayList<Integer> usedOreSlots = new ArrayList();
					if (pattern.recipe instanceof ShapedOreRecipe || pattern.recipe instanceof ShapelessOreRecipe)
					{
						oreInputs = pattern.recipe instanceof ShapedOreRecipe ? ((ShapedOreRecipe) pattern.recipe).getInput() : ((ShapelessOreRecipe) pattern.recipe).getInput().toArray();
					}
					for (int i = 0; i < 9; i++)
					{
						if (pattern.inv[i] != null)
						{
							Object query = pattern.inv[i].copy();
							int querySize = pattern.inv[i].stackSize;

							FluidStack fs = FluidContainerRegistry.getFluidForFilledItem(pattern.inv[i]);
							if (fs != null)
							{
								fs.amount *= querySize;
								boolean hasFluid = false;
								for (FluidTank tank : this.tanks)
								{
									if (tank.getFluid() != null && tank.getFluid().containsFluid(fs))
									{
										hasFluid = true;
										break;
									}
								}
								if (hasFluid)
									query = fs;
							}

							if (query instanceof ItemStack && oreInputs != null)
								for (int iOre = 0; iOre < oreInputs.length; iOre++)
								{
									if (!usedOreSlots.contains(iOre))
										if (Utils.stackMatchesObject((ItemStack) query, oreInputs[iOre], true))
										{
											query = oreInputs[iOre];
											querySize = 1;
											break;
										}
								}
							boolean taken = false;
							for (int j = 0; j < outputBuffer.length; j++)
							{
								if (taken = this.consumeItem(query, querySize, outputBuffer[j], outputList))
									break;
							}
							if (!taken)
								this.consumeItem(query, querySize, this.inventory, outputList);
						}
					}
					outputBuffer[p] = outputList.toArray(new ItemStack[0]);
					update = true;
				}
			}
		}
		TileEntity inventory = this.worldObj.getTileEntity(this.xCoord + (this.facing == 4 ? 2 : this.facing == 5 ? -2 : 0), this.yCoord, this.zCoord + (this.facing == 2 ? 2 : this.facing == 3 ? -2 : 0));
		for (int buffer = 0; buffer < outputBuffer.length; buffer++)
		{
			if (outputBuffer[buffer] != null && outputBuffer[buffer].length > 0)
				for (int iOutput = 0; iOutput < outputBuffer[buffer].length; iOutput++)
				{
					ItemStack output = outputBuffer[buffer][iOutput];
					if (output != null && output.stackSize > 0)
					{
						if (!this.isRecipeIngredient(output, buffer))
							if (inventory instanceof ISidedInventory && ((ISidedInventory) inventory).getAccessibleSlotsFromSide(this.facing).length > 0 || inventory instanceof IInventory && ((IInventory) inventory).getSizeInventory() > 0)
							{
								output = Utils.insertStackIntoInventory((IInventory) inventory, output, this.facing);
								if (output == null || output.stackSize <= 0)
									continue;
							}

						int free = -1;
						if (iOutput == 0)//Main recipe output
						{
							if (this.inventory[18 + buffer] == null && free < 0)
								free = 18 + buffer;
							else if (this.inventory[18 + buffer] != null && OreDictionary.itemMatches(output, this.inventory[18 + buffer], true) && this.inventory[18 + buffer].stackSize + output.stackSize <= this.inventory[18 + buffer].getMaxStackSize())
							{
								this.inventory[18 + buffer].stackSize += output.stackSize;
								free = -1;
								break;
							}
						}
						else
							for (int i = 0; i < this.inventory.length; i++)
							{
								if (this.inventory[i] == null && free < 0)
									free = i;
								else if (this.inventory[i] != null && OreDictionary.itemMatches(output, this.inventory[i], true) && this.inventory[i].stackSize + output.stackSize <= this.inventory[i].getMaxStackSize())
								{
									this.inventory[i].stackSize += output.stackSize;
									free = -1;
									break;
								}
							}
						if (free >= 0)
							this.inventory[free] = output.copy();
					}
				}
		}
		for (int i = 0; i < 3; i++)
		{
			if (inventory instanceof ISidedInventory && ((ISidedInventory) inventory).getAccessibleSlotsFromSide(this.facing).length > 0 || inventory instanceof IInventory && ((IInventory) inventory).getSizeInventory() > 0)
				if (!this.isRecipeIngredient(this.inventory[18 + i], i))
					this.inventory[18 + i] = Utils.insertStackIntoInventory((IInventory) inventory, this.inventory[18 + i], this.facing);
		}
		if (update)
		{
			this.markDirty();
			this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
		}
	}

	public boolean consumeItem(Object query, int querySize, ItemStack[] inventory, ArrayList<ItemStack> containerItems)
	{
		if (query instanceof FluidStack)
			for (FluidTank tank : this.tanks)
			{
				if (tank.getFluid() != null && tank.getFluid().containsFluid((FluidStack) query))
				{
					tank.drain(((FluidStack) query).amount, true);
					this.markDirty();
					this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
					return true;
				}
			}

		for (int i = 0; i < inventory.length; i++)
		{
			if (inventory[i] != null && Utils.stackMatchesObject(inventory[i], query, true))
			{
				int taken = Math.min(querySize, inventory[i].stackSize);
				boolean doTake = true;
				if (inventory[i].getItem().hasContainerItem(inventory[i]))
				{
					ItemStack container = inventory[i].getItem().getContainerItem(inventory[i]);
					if (container != null && inventory[i].getItem().doesContainerItemLeaveCraftingGrid(inventory[i]))
					{
						containerItems.add(container.copy());
						if (inventory[i].stackSize - taken <= 0)
						{
							inventory[i] = null;
							doTake = false;
						}
					}
					else if (inventory[i].stackSize - taken <= 0)
					{
						inventory[i] = container;
						doTake = false;
					}
				}
				if (doTake)
				{
					inventory[i].stackSize -= taken;
					if (inventory[i].stackSize <= 0)
						inventory[i] = null;
				}
				querySize -= taken;
				if (querySize <= 0)
					break;
			}
		}
		return query == null || querySize <= 0;
	}

	public boolean hasIngredients(CrafterPatternInventory pattern, ArrayList<ItemStack> queryList)
	{
		Object[] oreInputs = null;
		ArrayList<Integer> usedOreSlots = new ArrayList();
		if (pattern.recipe instanceof ShapedOreRecipe || pattern.recipe instanceof ShapelessOreRecipe)
		{
			oreInputs = pattern.recipe instanceof ShapedOreRecipe ? ((ShapedOreRecipe) pattern.recipe).getInput() : ((ShapelessOreRecipe) pattern.recipe).getInput().toArray();
		}
		boolean match = true;
		for (int i = 0; i < 9; i++)
		{
			if (pattern.inv[i] != null)
			{
				FluidStack fs = FluidContainerRegistry.getFluidForFilledItem(pattern.inv[i]);
				if (fs != null)
				{
					boolean hasFluid = false;
					for (FluidTank tank : this.tanks)
					{
						if (tank.getFluid() != null && tank.getFluid().containsFluid(fs))
						{
							hasFluid = true;
							break;
						}
					}
					if (hasFluid)
						continue;
				}

				Object query = pattern.inv[i].copy();
				int querySize = pattern.inv[i].stackSize;
				if (oreInputs != null)
				{
					for (int iOre = 0; iOre < oreInputs.length; iOre++)
					{
						if (!usedOreSlots.contains(iOre))
							if (Utils.stackMatchesObject((ItemStack) query, oreInputs[iOre], true))
							{
								query = oreInputs[iOre];
								querySize = 1;
								break;
							}
					}
				}

				Iterator<ItemStack> it = queryList.iterator();
				while (it.hasNext())
				{
					ItemStack next = it.next();
					if (Utils.stackMatchesObject(next, query, true))
					{
						int taken = Math.min(querySize, next.stackSize);
						next.stackSize -= taken;
						if (next.stackSize <= 0)
							it.remove();
						querySize -= taken;
						if (querySize <= 0)
							break;
					}
				}
				if (querySize > 0)
				{
					match = false;
					break;
				}
			}
		}
		return match;
	}

	public boolean canOutput(ItemStack output, int iPattern)
	{
		if (this.inventory[18 + iPattern] == null)
			return true;
		return OreDictionary.itemMatches(output, this.inventory[18 + iPattern], true) && ItemStack.areItemStackTagsEqual(output, this.inventory[18 + iPattern]) && this.inventory[18 + iPattern].stackSize + output.stackSize <= this.inventory[18 + iPattern].getMaxStackSize();
	}

	public boolean isRecipeIngredient(ItemStack stack, int slot)
	{
		if (slot - 1 < this.patterns.length)
		{
			for (int p = slot + 1; p < this.patterns.length; p++)
			{
				CrafterPatternInventory pattern = this.patterns[p];
				for (int i = 0; i < 9; i++)
				{
					if (pattern.inv[i] != null && OreDictionary.itemMatches(pattern.inv[i], stack, false))
						return true;
				}
			}
		}
		return false;
	}

	@Override
	public void readCustomNBT(NBTTagCompound nbt, boolean descPacket)
	{
		super.readCustomNBT(nbt, descPacket);
		this.facing = nbt.getInteger("facing");
		this.energyStorage.readFromNBT(nbt);

		this.tanks[0].readFromNBT(nbt.getCompoundTag("tank0"));
		this.tanks[1].readFromNBT(nbt.getCompoundTag("tank1"));
		this.tanks[2].readFromNBT(nbt.getCompoundTag("tank2"));

		if (!descPacket)
		{
			this.inventory = Utils.readInventory(nbt.getTagList("inventory", 10), 21);
			for (int iPattern = 0; iPattern < this.patterns.length; iPattern++)
			{
				NBTTagList patternList = nbt.getTagList("pattern" + iPattern, 10);
				this.patterns[iPattern] = new CrafterPatternInventory(this);
				this.patterns[iPattern].readFromNBT(patternList);
			}
		}
	}

	@Override
	public void writeCustomNBT(NBTTagCompound nbt, boolean descPacket)
	{
		super.writeCustomNBT(nbt, descPacket);
		nbt.setInteger("facing", this.facing);
		this.energyStorage.writeToNBT(nbt);

		NBTTagCompound tankTag0 = this.tanks[0].writeToNBT(new NBTTagCompound());
		nbt.setTag("tank0", tankTag0);
		NBTTagCompound tankTag1 = this.tanks[1].writeToNBT(new NBTTagCompound());
		nbt.setTag("tank1", tankTag1);
		NBTTagCompound tankTag2 = this.tanks[2].writeToNBT(new NBTTagCompound());
		nbt.setTag("tank2", tankTag2);

		if (!descPacket)
		{
			nbt.setTag("inventory", Utils.writeInventory(this.inventory));
			for (int iPattern = 0; iPattern < this.patterns.length; iPattern++)
			{
				NBTTagList patternList = new NBTTagList();
				this.patterns[iPattern].writeToNBT(patternList);
				nbt.setTag("pattern" + iPattern, patternList);
			}
		}
	}

	@Override
	public void receiveMessageFromClient(NBTTagCompound message)
	{
		if (message.hasKey("buttonID"))
		{
			int id = message.getInteger("buttonID");
			if (id >= 0 && id < this.patterns.length)
			{
				CrafterPatternInventory pattern = this.patterns[id];
				for (int i = 0; i < pattern.inv.length; i++)
				{
					pattern.inv[i] = null;
				}
			}
		}
		else if (message.hasKey("patternSync"))
		{
			int r = message.getInteger("recipe");
			NBTTagList list = message.getTagList("patternSync", 10);
			CrafterPatternInventory pattern = this.patterns[r];
			for (int i = 0; i < list.tagCount(); i++)
			{
				NBTTagCompound itemTag = list.getCompoundTagAt(i);
				pattern.inv[itemTag.getInteger("slot")] = ItemStack.loadItemStackFromNBT(itemTag);
			}
		}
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
				this.renderAABB = AxisAlignedBB.getBoundingBox(this.xCoord - 1, this.yCoord, this.zCoord - 1, this.xCoord + 2, this.yCoord + 3, this.zCoord + 2);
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
		if (this.pos < 9 || this.pos == 10 || this.pos == 13 || this.pos == 16 || this.pos == 22)
			return new float[] { 0, 0, 0, 1, 1, 1 };

		float xMin = 0;
		float yMin = 0;
		float zMin = 0;
		float xMax = 1;
		float yMax = 1;
		float zMax = 1;

		if (this.pos % 9 < 3 && this.facing == 2 || this.pos % 9 >= 6 && this.facing == 3)
			zMin = .25f;
		else if (this.pos % 9 < 3 && this.facing == 3 || this.pos % 9 >= 6 && this.facing == 2)
			zMax = .75f;
		else if (this.pos % 9 < 3 && this.facing == 4 || this.pos % 9 >= 6 && this.facing == 5)
			xMin = .25f;
		else if (this.pos % 9 < 3 && this.facing == 5 || this.pos % 9 >= 6 && this.facing == 4)
			xMax = .75f;

		if (this.pos % 3 == 0 && this.facing == 4 || this.pos % 3 == 2 && this.facing == 5)
			zMin = .1875f;
		else if (this.pos % 3 == 0 && this.facing == 5 || this.pos % 3 == 2 && this.facing == 4)
			zMax = .8125f;
		else if (this.pos % 3 == 0 && this.facing == 3 || this.pos % 3 == 2 && this.facing == 2)
			xMin = .1875f;
		else if (this.pos % 3 == 0 && this.facing == 2 || this.pos % 3 == 2 && this.facing == 3)
			xMax = .8125f;

		return new float[] { xMin, yMin, zMin, xMax, yMax, zMax };
	}

	@Override
	public void invalidate()
	{
		super.invalidate();

		if (this.formed && !this.worldObj.isRemote)
		{
			//			int f = facing;
			TileEntity master = this.master();
			if (master == null)
				master = this;

			int startX = master.xCoord;
			int startY = master.yCoord;
			int startZ = master.zCoord;

			for (int yy = -1; yy <= 1; yy++)
			{
				for (int zz = -1; zz <= 1; zz++)
				{
					for (int xx = -1; xx <= 1; xx++)
					{
						ItemStack s = null;
						TileEntity te = this.worldObj.getTileEntity(startX + xx, startY + yy, startZ + zz);
						if (te instanceof TileEntityAssembler)
						{
							s = ((TileEntityAssembler) te).getOriginalBlock();
							((TileEntityAssembler) te).formed = false;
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
							if (tile instanceof TileEntityStructuralArm)
								((TileEntityStructuralArm) tile).facing = this.facing < 4 ? xx == -1 ? 4 : 5 : zz == -1 ? 2 : 3;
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
		TileEntityAssembler master = this.master();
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
		TileEntityAssembler master = this.master();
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
		TileEntityAssembler master = this.master();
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
		TileEntityAssembler master = this.master();
		if (master != null)
		{
			master.setInventorySlotContents(slot, stack);
			return;
		}
		this.inventory[slot] = stack;
		if (stack != null && stack.stackSize > this.getInventoryStackLimit())
			stack.stackSize = this.getInventoryStackLimit();
		this.markDirty();
	}

	@Override
	public String getInventoryName()
	{
		return "IEAssembler";
	}

	@Override
	public boolean hasCustomInventoryName()
	{
		return false;
	}

	@Override
	public int getInventoryStackLimit()
	{
		return 64;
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
		TileEntityAssembler master = this.master();
		if (master != null && slot < 18)
			return master.isItemValidForSlot(slot, stack);
		return true;
	}

	@Override
	public int[] getAccessibleSlotsFromSide(int side)
	{
		if (!this.formed)
			return new int[0];
		if (this.pos == 10 || this.pos == 16)
			return new int[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17 };
		return new int[0];
	}

	@Override
	public boolean canInsertItem(int slot, ItemStack stack, int side)
	{
		if (!this.formed)
			return true;
		TileEntityAssembler master = this.master();
		if (master == null)
			return this.isItemValidForSlot(slot, stack);
		if (this.pos == 10)
			return master.canInsertItem(slot, stack, side);
		return false;
	}

	@Override
	public boolean canExtractItem(int slot, ItemStack stack, int side)
	{
		if (!this.formed)
			return true;
		TileEntityAssembler master = this.master();
		if (master == null)
			return true;
		if (this.pos == 16)
			return master.canExtractItem(slot, stack, side);
		return false;
	}

	@Override
	public boolean canConnectEnergy(ForgeDirection from)
	{
		return this.formed && this.pos == 22 && from == ForgeDirection.UP;
	}

	@Override
	public int receiveEnergy(ForgeDirection from, int maxReceive, boolean simulate)
	{
		if (this.formed && this.pos == 22 && from == ForgeDirection.UP)
		{
			TileEntityAssembler master = this.master();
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
		TileEntityAssembler master = this.master();
		if (master != null)
			return master.energyStorage.getEnergyStored();
		return this.energyStorage.getEnergyStored();
	}

	@Override
	public int getMaxEnergyStored(ForgeDirection from)
	{
		TileEntityAssembler master = this.master();
		if (master != null)
			return master.energyStorage.getMaxEnergyStored();
		return this.energyStorage.getMaxEnergyStored();
	}

	@Override
	public int fill(ForgeDirection from, FluidStack resource, boolean doFill)
	{
		if (resource == null)
			return 0;
		TileEntityAssembler master = this.master();
		if (master != null)
			return master.fill(from, resource, doFill);
		int fill = -1;
		for (FluidTank tank : this.tanks)
		{
			if (tank.getFluid() != null && tank.getFluid().isFluidEqual(resource))
			{
				fill = tank.fill(resource, doFill);
				break;
			}
		}
		if (fill == -1)
			for (FluidTank tank : this.tanks)
			{
				fill = tank.fill(resource, doFill);
				if (fill > 0)
					break;
			}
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
		return this.formed && this.pos == 1 && from == ForgeDirection.getOrientation(this.facing);
	}

	@Override
	public boolean canDrain(ForgeDirection from, Fluid fluid)
	{
		return false;
	}

	@Override
	public FluidTankInfo[] getTankInfo(ForgeDirection from)
	{
		if (this.pos == 1 && from == ForgeDirection.getOrientation(this.facing))
		{
			TileEntityAssembler master = this.master();
			if (master != null)
				return new FluidTankInfo[] { master.tanks[0].getInfo(), master.tanks[1].getInfo(), master.tanks[2].getInfo() };
			return new FluidTankInfo[] { this.tanks[0].getInfo(), this.tanks[1].getInfo(), this.tanks[2].getInfo() };
		}
		return new FluidTankInfo[0];
	}

	public static class CrafterPatternInventory implements IInventory
	{
		public ItemStack[] inv = new ItemStack[10];
		public IRecipe recipe;
		final TileEntityAssembler tile;

		public CrafterPatternInventory(TileEntityAssembler tile)
		{
			this.tile = tile;
		}

		@Override
		public int getSizeInventory()
		{
			return 10;
		}

		@Override
		public ItemStack getStackInSlot(int slot)
		{
			return this.inv[slot];
		}

		@Override
		public ItemStack decrStackSize(int slot, int amount)
		{
			ItemStack stack = this.getStackInSlot(slot);

			if (slot < 9 && stack != null)
				if (stack.stackSize <= amount)
					this.setInventorySlotContents(slot, null);
				else
				{
					stack = stack.splitStack(amount);
					if (stack.stackSize == 0)
						this.setInventorySlotContents(slot, null);
				}
			return stack;
		}

		@Override
		public ItemStack getStackInSlotOnClosing(int slot)
		{
			ItemStack stack = this.getStackInSlot(slot);
			if (stack != null)
				this.setInventorySlotContents(slot, null);
			return stack;
		}

		@Override
		public void setInventorySlotContents(int slot, ItemStack stack)
		{
			if (slot < 9)
			{
				this.inv[slot] = stack;
				if (stack != null && stack.stackSize > this.getInventoryStackLimit())
					stack.stackSize = this.getInventoryStackLimit();
			}
			this.recalculateOutput();
		}

		public void recalculateOutput()
		{
			InventoryCrafting invC = new Utils.InventoryCraftingFalse(3, 3);
			for (int j = 0; j < 9; j++)
			{
				invC.setInventorySlotContents(j, this.inv[j]);
			}
			this.recipe = Utils.findRecipe(invC, this.tile.getWorldObj());
			this.inv[9] = this.recipe != null ? this.recipe.getCraftingResult(invC) : null;
		}

		public ArrayList<ItemStack> getTotalPossibleOutputs()
		{
			ArrayList<ItemStack> outputList = new ArrayList<>();
			outputList.add(this.inv[9].copy());
			for (int i = 0; i < 9; i++)
			{
				FluidStack fs = FluidContainerRegistry.getFluidForFilledItem(this.inv[i]);
				if (fs != null)
				{
					boolean hasFluid = false;
					for (FluidTank tank : this.tile.tanks)
					{
						if (tank.getFluid() != null && tank.getFluid().containsFluid(fs))
						{
							hasFluid = true;
							break;
						}
					}
					if (hasFluid)
						continue;
				}

				ItemStack container = this.inv[i].getItem().getContainerItem(this.inv[i]);
				if (container != null && this.inv[i].getItem().doesContainerItemLeaveCraftingGrid(this.inv[i]))
					outputList.add(container.copy());
			}
			return outputList;
		}

		@Override
		public String getInventoryName()
		{
			return "IECrafterPattern";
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
		public boolean isUseableByPlayer(EntityPlayer player)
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
			return true;
		}

		@Override
		public void markDirty()
		{
			this.tile.markDirty();
		}

		public void writeToNBT(NBTTagList list)
		{
			for (int i = 0; i < this.inv.length; i++)
			{
				if (this.inv[i] != null)
				{
					NBTTagCompound itemTag = new NBTTagCompound();
					itemTag.setByte("Slot", (byte) i);
					this.inv[i].writeToNBT(itemTag);
					list.appendTag(itemTag);
				}
			}

		}

		public void readFromNBT(NBTTagList list)
		{
			for (int i = 0; i < list.tagCount(); i++)
			{
				NBTTagCompound itemTag = list.getCompoundTagAt(i);
				int slot = itemTag.getByte("Slot") & 255;
				if (slot >= 0 && slot < this.getSizeInventory())
					this.inv[slot] = ItemStack.loadItemStackFromNBT(itemTag);
			}
			this.recalculateOutput();
		}
	}

}