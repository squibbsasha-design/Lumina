package lumina.backend;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.plugin.Plugin;

public class LuminaPlugin extends Plugin {
    @Override
    public void onEnable() {
        Grasscutter.getHttpServer().addRouter(LuminaRouter.class);
        Grasscutter.getLogger().info("[Lumina] command backend enabled");
    }
}
