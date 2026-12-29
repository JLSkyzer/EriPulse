package fr.eri.eripulse.qa;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Private QA-only real overlays; no classes or registration in the distributed mod. */
@Mod.EventBusSubscriber(modid="eripulse",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class OverlayAttributionProbe {
  private static final class Named implements IGuiOverlay{
     public void render(ForgeGui gui,GuiGraphics graphics,float partial,int w,int h){graphics.fill(10,10,20,20,0xff55aa66);}
  }
  @SubscribeEvent public static void register(RegisterGuiOverlaysEvent e){
    if(!Boolean.getBoolean("eripulse.overlayProbe"))return;
    e.registerAboveAll("qa_named",new Named());
    e.registerAboveAll("qa_lambda",(gui,graphics,partial,w,h)->graphics.fill(25,10,35,20,0xff4455aa));
  }
}
