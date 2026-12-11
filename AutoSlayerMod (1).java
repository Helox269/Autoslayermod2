package com.example.autoslayer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.monster.EntityBlaze;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.monster.EntitySpider;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.StringUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

@Mod(modid = "autoslayer", version = "1.0", clientSideOnly = true)
public class AutoSlayerMod {
    // Settings
    private static final Class<?>[] MOBS = {
        EntityZombie.class, EntitySpider.class, EntityWolf.class, EntityEnderman.class, EntityBlaze.class
    };
    private static final String[] NAMES = {"Zombie", "Spider", "Wolf", "Enderman", "Blaze"};
    private static final String HEAL_ITEM = "Wand of Atonement";  // part of your healing item's name
    private static final String FIRE_WAND = "Fire Veil Wand";      // part of your fire wand's name
    private static final String ORB = "Mana Flux";                // part of your power orb's name
    private static final int WAND_COOLDOWN = 100;                 // ticks (100 = 5 seconds)
    private static final int ORB_COOLDOWN = 600;                  // ticks (600 = 30 seconds)
    private static final float HEAL_BELOW = 0.6F;                 // heal under 60% health
    private static final double RANGE = 20.0;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final KeyBinding toggle = new KeyBinding("Toggle auto slayer", Keyboard.KEY_L, "Auto Slayer");
    private final KeyBinding next = new KeyBinding("Change slayer type", Keyboard.KEY_O, "Auto Slayer");
    private int type; // 0 = Zombie
    private boolean enabled, bossMode;
    private Object world;
    private int attackDelay, healDelay, wandDelay, orbDelay;

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        ClientRegistry.registerKeyBinding(toggle);
        ClientRegistry.registerKeyBinding(next);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent e) {
        if (mc.thePlayer == null) return;
        if (next.isPressed()) {
            type = (type + 1) % MOBS.length;
            bossMode = false;
            release();
            say("Slayer type: " + NAMES[type]);
        }
        if (!toggle.isPressed()) return;
        enabled = !enabled;
        bossMode = false;
        world = mc.theWorld;
        release();
        say(enabled ? "ON" : "OFF");
    }

    /** Main loop: runs 20 times a second. */
    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !enabled) return;
        if (mc.thePlayer == null || mc.theWorld != world || mc.thePlayer.getHealth() <= 0) {
            enabled = false;
            release();
            return;
        }
        if (mc.currentScreen != null) { release(); return; }
        if (attackDelay > 0) attackDelay--;
        if (healDelay > 0) healDelay--;
        if (wandDelay > 0) wandDelay--;
        if (orbDelay > 0) orbDelay--;

        if (mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth() < HEAL_BELOW && healDelay == 0) {
            heal();
            return;
        }

        EntityLivingBase boss = findBoss();
        if ((boss != null) != bossMode) {
            bossMode = boss != null;
            say(bossMode ? "Boss fight mode" : "Back to farming");
        }

        EntityLivingBase target = bossMode ? boss : nearestMob(mc.thePlayer, RANGE);
        if (target == null) { release(); return; }
        fight(target);
    }

    /** Finds your boss through its "Spawned by: <you>" name tag. */
    private EntityLivingBase findBoss() {
        String tag = "Spawned by: " + mc.thePlayer.getName();
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand)) continue;
            String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (name.endsWith(tag)) return nearestMob(en, 6.0);
        }
        return null;
    }

    private EntityLivingBase nearestMob(Entity from, double range) {
        EntityLivingBase best = null;
        double bestDist = range;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!MOBS[type].isInstance(en) || en.isDead || ((EntityLivingBase) en).getHealth() <= 0) continue;
            if (Math.abs(en.posY - mc.thePlayer.posY) > 4) continue;
            double d = from.getDistanceToEntity(en);
            if (d < bestDist) { bestDist = d; best = (EntityLivingBase) en; }
        }
        return best;
    }

    private void fight(EntityLivingBase t) {
        int slot = findSword();
        if (slot >= 0) mc.thePlayer.inventory.currentItem = slot;

        double dx = t.posX - mc.thePlayer.posX;
        double dz = t.posZ - mc.thePlayer.posZ;
        double dy = (t.posY + t.getEyeHeight() * 0.8) - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double flat = Math.sqrt(dx * dx + dz * dz);
        mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));

        // Keep some distance from the boss, get closer to normal mobs
        double stopAt = bossMode ? 2.7 : 2.0;
        press(mc.gameSettings.keyBindForward, flat > stopAt);
        press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally);

        if (attackDelay == 0 && mc.thePlayer.getDistanceToEntity(t) <= 3.0 && mc.thePlayer.canEntityBeSeen(t)) {
            mc.thePlayer.swingItem();
            mc.playerController.attackEntity(mc.thePlayer, t);
            attackDelay = bossMode ? 2 : 3; // ticks between hits
        }

        // Fire Veil Wand when the target is close, Mana Flux orb on its own timer
        if (wandDelay == 0 && mc.thePlayer.getDistanceToEntity(t) <= 5.0) {
            wandDelay = WAND_COOLDOWN;
            useItem(FIRE_WAND);
        }
        if (orbDelay == 0) {
            orbDelay = ORB_COOLDOWN;
            useItem(ORB);
        }
    }

    private void heal() {
        healDelay = 140; // about 7 seconds; match your wand's heal duration
        if (!useItem(HEAL_ITEM)) { say("No healing item in hotbar"); healDelay = 200; }
    }

    /** Right-clicks the hotbar item whose name contains the given text. */
    private boolean useItem(String part) {
        int slot = findSlot(part);
        if (slot < 0) return false;
        int previous = mc.thePlayer.inventory.currentItem;
        mc.thePlayer.inventory.currentItem = slot;
        // sendUseItem syncs the held slot to the server before using it
        mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, mc.thePlayer.inventory.getCurrentItem());
        mc.thePlayer.inventory.currentItem = previous;
        return true;
    }

    /** Any sword works: keeps the sword you hold, otherwise takes the first sword in the hotbar. */
    private int findSword() {
        int held = mc.thePlayer.inventory.currentItem;
        if (isSword(mc.thePlayer.inventory.getStackInSlot(held))) return held;
        for (int i = 0; i < 9; i++) {
            if (isSword(mc.thePlayer.inventory.getStackInSlot(i))) return i;
        }
        return -1;
    }

    private boolean isSword(ItemStack s) {
        if (s == null || !(s.getItem() instanceof ItemSword)) return false;
        String name = StringUtils.stripControlCodes(s.getDisplayName());
        // Swords that are really your wands or orb don't count as weapons
        return !name.contains(HEAL_ITEM) && !name.contains(FIRE_WAND) && !name.contains(ORB);
    }

    private int findSlot(String part) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.thePlayer.inventory.getStackInSlot(i);
            if (s != null && StringUtils.stripControlCodes(s.getDisplayName()).contains(part)) return i;
        }
        return -1;
    }

    private void press(KeyBinding key, boolean down) {
        KeyBinding.setKeyBindState(key.getKeyCode(), down);
    }

    private void release() {
        press(mc.gameSettings.keyBindForward, false);
        press(mc.gameSettings.keyBindJump, false);
    }

    private void say(String msg) {
        mc.thePlayer.addChatMessage(new ChatComponentText("[AutoSlayer] " + msg));
    }
}
