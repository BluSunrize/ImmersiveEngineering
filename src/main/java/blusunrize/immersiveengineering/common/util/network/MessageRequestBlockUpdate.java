package blusunrize.immersiveengineering.common.util.network;

import com.gamerforea.immersiveengineering.NetworkMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public class MessageRequestBlockUpdate implements IMessage
{
	int x, y, z, dim;

	public MessageRequestBlockUpdate(int x, int y, int z, int dimension)
	{
		this.x = x;
		this.y = y;
		this.z = z;
		this.dim = dimension;
	}

	public MessageRequestBlockUpdate()
	{
	}

	@Override
	public void fromBytes(ByteBuf buf)
	{
		this.x = buf.readInt();
		this.y = buf.readInt();
		this.z = buf.readInt();
		this.dim = buf.readInt();
	}

	@Override
	public void toBytes(ByteBuf buf)
	{
		buf.writeInt(this.x).writeInt(this.y).writeInt(this.z).writeInt(this.dim);
	}

	public static class Handler implements IMessageHandler<MessageRequestBlockUpdate, IMessage>
	{
		@Override
		public IMessage onMessage(MessageRequestBlockUpdate message, MessageContext ctx)
		{
			/* TODO gamerforEA code replace, old code:
			if (FMLCommonHandler.instance().getEffectiveSide() == Side.SERVER)
			{
				World world = MinecraftServer.getServer().worldServerForDimension(message.dim);
				if (world != null)
					world.markBlockForUpdate(message.x, message.y, message.z);
			} */
			NetworkMessageHandler.handleRequestBlockUpdate(ctx.getServerHandler().playerEntity, message.x, message.y, message.z, message.dim);
			// TODO gamerforEA code end

			return null;
		}
	}
}