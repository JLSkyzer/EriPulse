package fr.eri.eripulse.network;

import fr.eri.eripulse.core.PacketCaptureRouter;
import net.minecraft.network.protocol.PacketFlow;

public final class PacketSide {
    private PacketSide() {}
    public static PacketCaptureRouter.Side sending(PacketFlow flow) { return flow==PacketFlow.SERVERBOUND?PacketCaptureRouter.Side.CLIENT:PacketCaptureRouter.Side.SERVER; }
    public static PacketCaptureRouter.Side receiving(PacketFlow flow) { return flow==PacketFlow.CLIENTBOUND?PacketCaptureRouter.Side.CLIENT:PacketCaptureRouter.Side.SERVER; }
}
