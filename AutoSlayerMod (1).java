package com.example.autoslayer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.monster.EntityBlaze;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.monster.EntitySpider;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.StringUtils;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Collection;
import java.util.List;
import java.util.Properties;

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
    private static final String AOTV = "Aspect of the Void";    // part of your teleport item's name
    private static final double AOTV_DISTANCE = 14.0;             // teleport when the target is farther than this
    private static final int AOTV_COOLDOWN = 20;                  // ticks between teleports (20 = 1 second)
    private static final String ICE_WAND = "Ice Spray Wand";      // part of your ice wand's name
    private static final int ICE_COOLDOWN = 100;                  // ticks (100 = 5 seconds)
    private static final int WAND_COOLDOWN = 100;                 // ticks (100 = 5 seconds)
    private static final int ORB_COOLDOWN = 600;                  // ticks (600 = 30 seconds)
    // Dungeon loop: CHECK these on FakePixel, they are Hypixel's defaults
    private static final String[] FLOORS = {
        "catacombs_floor_one", "catacombs_floor_two", "catacombs_floor_three", "catacombs_floor_four",
        "catacombs_floor_five", "catacombs_floor_six", "catacombs_floor_seven",
        "master_catacombs_floor_one", "master_catacombs_floor_two", "master_catacombs_floor_three",
        "master_catacombs_floor_four", "master_catacombs_floor_five", "master_catacombs_floor_six",
        "master_catacombs_floor_seven"
    };
    private static final String JOIN_COMMAND = "/joindungeon %s"; // %s = floor name
    private static final String DUNGEON_TEXT = "The Catacombs";   // shown on the scoreboard inside a dungeon
    private static final String RUN_END_TEXT = "Team Score";      // chat line when a run ends
    // Item abilities are found by reading the item's description (lore)
    private static final String RIGHT_CLICK_TEXT = "RIGHT CLICK";  // sword ability marker
    private static final String SNEAK_TEXT = "SNEAK";              // armor ability marker
    private static final int SWORD_ABILITY_COOLDOWN = 60;          // ticks between sword abilities (60 = 3 seconds)
    private static final double SWORD_ABILITY_RANGE = 8.0;         // use it when the target is this close
    private static final int SNEAK_COOLDOWN = 100;                 // ticks between sneak abilities (100 = 5 seconds)
    private static final int SNEAK_TICKS = 6;                      // how long to hold sneak
    private static final float BURST_DROP = 0.35F;               // losing this much health in 1 second = big hit, escape
    private static final float LOW_HP_STOP = 0.2F;               // stop fighting below 20% health until it recovers
    private static final int HUD_X = 4, HUD_Y = 4;                // where the status text is drawn
    private static final float HEAL_BELOW = 0.6F;                 // heal under 60% health
    private static final double RANGE = 20.0;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final KeyBinding toggle = new KeyBinding("Toggle auto slayer", Keyboard.KEY_L, "Auto Slayer");
    private final KeyBinding next = new KeyBinding("Change slayer type", Keyboard.KEY_O, "Auto Slayer");
    private int type; // 0 = Zombie
    private boolean enabled, bossMode;
    private Object world;
    private int attackDelay, healDelay, wandDelay, orbDelay;
    private double lastX, lastZ;
    private int stuckTicks, ignoreTicks;
    private boolean strafeRight;
    private Entity ignored;
    private final KeyBinding dungeonKey = new KeyBinding("Toggle dungeon loop", Keyboard.KEY_P, "Auto Slayer");
    private final KeyBinding floorKey = new KeyBinding("Next dungeon floor", Keyboard.KEY_U, "Auto Slayer");
    private boolean dungeonMode, runFinished, needJoin, aotvAimed;
    private int aotvDelay;

    // Self-learning: tuned after every boss fight and saved in .minecraft/config/autoslayer.properties
    private static final int[] ATTACK_DELAYS = {1, 2, 3};
    private float healBelow = HEAL_BELOW;
    private int delayIdx = 1;
    private final long[] fightTime = new long[3]; // ticks the last boss took per attack speed, 0 = not tried yet
    private boolean inFight;
    private long tickCounter, fightStart;
    private float minFrac = 1F;
    private int bossKills, deaths;
    private int swordDelay, sneakDelay, sneakTicks, iceDelay, panicTicks, hpIdx;
    private final float[] hpHist = new float[20]; // health over the last second
    private int floorIdx, dungeonDelay;

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        ClientRegistry.registerKeyBinding(toggle);
        loadLearning();
        ClientRegistry.registerKeyBinding(next);
        ClientRegistry.registerKeyBinding(dungeonKey);
        ClientRegistry.registerKeyBinding(floorKey);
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
        if (floorKey.isPressed()) {
            floorIdx = (floorIdx + 1) % FLOORS.length;
            say("Dungeon floor: " + FLOORS[floorIdx]);
        }
        if (dungeonKey.isPressed()) {
            dungeonMode = !dungeonMode;
            enabled = dungeonMode;
            world = mc.theWorld;
            bossMode = false;
            runFinished = false;
            needJoin = false;
            dungeonDelay = 0;
            release();
            say("Dungeon loop " + (dungeonMode ? "ON, floor " + FLOORS[floorIdx] : "OFF"));
        }
        if (!toggle.isPressed()) return;
        dungeonMode = false;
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
        if (mc.thePlayer == null || mc.theWorld == null) {   // loading screen between worlds
            if (!dungeonMode) enabled = false;
            return;
        }
        if (mc.theWorld != world) {
            if (!dungeonMode) { enabled = false; release(); return; }
            world = mc.theWorld;
        }
        if (mc.thePlayer.getHealth() <= 0) {
            if (inFight) learn(true);
            if (!dungeonMode) enabled = false;
            release();
            return;
        }
        if (mc.currentScreen != null) { release(); return; }
        if (attackDelay > 0) attackDelay--;
        if (healDelay > 0) healDelay--;
        if (wandDelay > 0) wandDelay--;
        if (orbDelay > 0) orbDelay--;
        if (ignoreTicks > 0) ignoreTicks--;
        if (aotvDelay > 0) aotvDelay--;
        tickCounter++;
        float hpNow = mc.thePlayer.getHealth();
        float hpOld = hpHist[hpIdx];
        hpHist[hpIdx] = hpNow;
        hpIdx = (hpIdx + 1) % hpHist.length;
        if (bossMode && panicTicks == 0 && hpOld > 0 && (hpOld - hpNow) / mc.thePlayer.getMaxHealth() >= BURST_DROP) {
            panicTicks = 40; // 2 seconds of escaping
            healDelay = 0;
            say("Big hit! Escaping");
        }
        if (swordDelay > 0) swordDelay--;
        if (iceDelay > 0) iceDelay--;
        if (sneakDelay > 0) sneakDelay--;
        if (sneakTicks > 0) {
            press(mc.gameSettings.keyBindSneak, true);
            if (--sneakTicks == 0) press(mc.gameSettings.keyBindSneak, false);
        }
        if (inFight) minFrac = Math.min(minFrac, mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth());
        if (dungeonMode && handleDungeon()) return;

        if (panicTicks > 0) {
            panicTicks--;
            if (healDelay == 0) { heal(); return; }
            retreat();
            return;
        }

        if (mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth() < (bossMode ? Math.min(0.9F, healBelow + 0.1F) : healBelow) && healDelay == 0) {
            heal();
            return;
        }
        if (mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth() < LOW_HP_STOP) {
            retreat(); // too low: run away while healing and regen bring you back up
            return;
        }

        EntityLivingBase boss = findBoss();
        if ((boss != null) != bossMode) {
            bossMode = boss != null;
            say(bossMode ? "Boss fight mode" : "Back to farming");
            if (bossMode) {
                inFight = true;
                fightStart = tickCounter;
                minFrac = mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth();
            } else if (inFight) {
                learn(false);
            }
        }

        EntityLivingBase target = bossMode ? boss : nearestMob(mc.thePlayer, RANGE);
        if (target == null) { release(); return; }
        fight(target);
    }

    /** Finds your boss through the name tag that carries your name. */
    private EntityLivingBase findBoss() {
        String me = mc.thePlayer.getName();
        String tag = "Spawned by: " + me;
        String owned = me + "'s "; // FakePixel shows "[Lv91] <you>'s Enderman" above your boss
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (name.endsWith(tag) || name.contains(owned)) {
                EntityLivingBase boss = nearestMob(en, 6.0);
                if (boss != null) return boss;
            }
        }
        return null;
    }

    private EntityLivingBase nearestMob(Entity from, double range) {
        EntityLivingBase best = null;
        double bestDist = range;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(dungeonMode ? EntityMob.class : MOBS[type]).isInstance(en) || en.isDead || ((EntityLivingBase) en).getHealth() <= 0) continue;
            if (Math.abs(en.posY - mc.thePlayer.posY) > 4) continue;
            if (!bossMode && en == ignored && ignoreTicks > 0) continue; // skip mobs we can't reach
            double d = from.getDistanceToEntity(en);
            if (d < bestDist) { bestDist = d; best = (EntityLivingBase) en; }
        }
        return best;
    }

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent e) {
        if (dungeonMode && StringUtils.stripControlCodes(e.message.getUnformattedText()).contains(RUN_END_TEXT)) {
            runFinished = true;
        }
    }

    /** Queues the chosen floor again when a run ends. Returns true while it is busy waiting or joining. */
    private boolean handleDungeon() {
        if (dungeonDelay > 0) { dungeonDelay--; release(); return true; }
        if (runFinished) {
            runFinished = false;
            needJoin = true;
            dungeonDelay = 300; // 15 seconds to let the score screen finish
            say("Run finished, restarting soon");
            return true;
        }
        if (needJoin || !inDungeon()) {
            needJoin = false;
            say("Joining " + FLOORS[floorIdx]);
            mc.thePlayer.sendChatMessage(String.format(JOIN_COMMAND, FLOORS[floorIdx]));
            dungeonDelay = 400; // wait 20 seconds for the dungeon to load
            return true;
        }
        return false; // inside a dungeon: fight whatever is nearby
    }

    private boolean inDungeon() {
        Scoreboard sb = mc.theWorld.getScoreboard();
        ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
        if (obj == null) return false;
        Collection<Score> scores = sb.getSortedScores(obj);
        for (Score sc : scores) {
            ScorePlayerTeam team = sb.getPlayersTeam(sc.getPlayerName());
            String line = StringUtils.stripControlCodes(ScorePlayerTeam.formatPlayerName(team, sc.getPlayerName()));
            if (line.contains(DUNGEON_TEXT)) return true;
        }
        return false;
    }

    @SubscribeEvent
    public void onRender(RenderGameOverlayEvent.Post e) {
        if (e.type != RenderGameOverlayEvent.ElementType.TEXT || !enabled || mc.thePlayer == null) return;
        float frac = mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth();
        String state = frac < LOW_HP_STOP ? "Low HP, waiting"
                : dungeonDelay > 0 ? "Joining / waiting"
                : bossMode ? "Boss fight" : "Farming";
        String what = dungeonMode ? "Dungeon " + FLOORS[floorIdx] : NAMES[type];
        mc.fontRendererObj.drawStringWithShadow("AutoSlayer ON: " + what + " | " + state, HUD_X, HUD_Y, 0x55FF55);
        mc.fontRendererObj.drawStringWithShadow("Heal at " + Math.round(healBelow * 100) + "% | hit every "
                + ATTACK_DELAYS[delayIdx] + " ticks", HUD_X, HUD_Y + 10, 0xFFFFFF);
        mc.fontRendererObj.drawStringWithShadow("Bosses " + bossKills + " | Deaths " + deaths, HUD_X, HUD_Y + 20, 0xFFFFFF);
    }

    /** Called when a boss fight ends (or you die): adjusts healing and attack speed for the next one. */
    private void learn(boolean died) {
        long ticks = tickCounter - fightStart;
        inFight = false;
        if (!died && ticks < 100) return; // too short to learn from

        if (died) deaths++; else bossKills++;
        String note = "";
        if (died || minFrac < 0.25F) {
            healBelow = Math.min(0.85F, healBelow + 0.1F);
            note = "heal earlier";
        } else if (minFrac > 0.7F) {
            healBelow = Math.max(0.35F, healBelow - 0.05F);
            note = "heal later";
        }
        if (!died) {
            fightTime[delayIdx] = ticks;
            int best = -1;
            for (int i = 0; i < fightTime.length; i++) {
                if (fightTime[i] == 0) { best = i; break; } // try every speed once first
            }
            if (best < 0) {
                best = 0;
                for (int i = 1; i < fightTime.length; i++) if (fightTime[i] < fightTime[best]) best = i;
            }
            delayIdx = best;
        }
        saveLearning();
        say((died ? "Died" : "Boss done in " + ticks / 20 + "s") + ", heal at " + Math.round(healBelow * 100)
                + "%, hit every " + ATTACK_DELAYS[delayIdx] + " ticks " + note);
    }

    private File learnFile() {
        return new File(mc.mcDataDir, "config/autoslayer.properties");
    }

    private void saveLearning() {
        try {
            Properties pr = new Properties();
            pr.setProperty("healBelow", String.valueOf(healBelow));
            pr.setProperty("delayIdx", String.valueOf(delayIdx));
            for (int i = 0; i < fightTime.length; i++) pr.setProperty("time" + i, String.valueOf(fightTime[i]));
            File f = learnFile();
            f.getParentFile().mkdirs();
            FileOutputStream out = new FileOutputStream(f);
            pr.store(out, "AutoSlayer learning");
            out.close();
        } catch (Exception ignored) { }
    }

    private void loadLearning() {
        try {
            File f = learnFile();
            if (!f.exists()) return;
            Properties pr = new Properties();
            FileInputStream in = new FileInputStream(f);
            pr.load(in);
            in.close();
            healBelow = Float.parseFloat(pr.getProperty("healBelow", String.valueOf(healBelow)));
            delayIdx = Integer.parseInt(pr.getProperty("delayIdx", String.valueOf(delayIdx)));
            for (int i = 0; i < fightTime.length; i++) fightTime[i] = Long.parseLong(pr.getProperty("time" + i, "0"));
        } catch (Exception ignored) { }
    }

    private void fight(EntityLivingBase t) {
        int slot = findSword();
        if (slot >= 0) mc.thePlayer.inventory.currentItem = slot;

        // Aim at the middle of the mob's body (Endermen are tall)
        AxisAlignedBB bb = t.getEntityBoundingBox();
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double dx = (bb.minX + bb.maxX) / 2 - eyes.xCoord;
        double dy = (bb.minY + bb.maxY) / 2 - eyes.yCoord;
        double dz = (bb.minZ + bb.maxZ) / 2 - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);
        mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));

        // Distance from your eyes to the closest point of the mob's body
        Vec3 near = new Vec3(clamp(eyes.xCoord, bb.minX, bb.maxX),
                clamp(eyes.yCoord, bb.minY, bb.maxY), clamp(eyes.zCoord, bb.minZ, bb.maxZ));
        double reach = eyes.distanceTo(near);

        boolean wantMove = reach > (bossMode ? 2.4 : 1.8);
        if (!groundAhead(mc.thePlayer.rotationYaw, 1.2, 4)) wantMove = false; // don't walk off the edge
        boolean above = bb.minY - mc.thePlayer.posY > 0.5;
        press(mc.gameSettings.keyBindForward, wantMove);
        press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally || (above && flat < 3.5));

        // Stuck detection: wanting to move but not moving
        double moved = Math.abs(mc.thePlayer.posX - lastX) + Math.abs(mc.thePlayer.posZ - lastZ);
        lastX = mc.thePlayer.posX;
        lastZ = mc.thePlayer.posZ;
        stuckTicks = (wantMove && moved < 0.03) ? stuckTicks + 1 : 0;

        if (stuckTicks > 15) {
            // Sidestep and jump to get around the corner or up the ledge
            if (stuckTicks % 20 == 0) strafeRight = !strafeRight;
            press(mc.gameSettings.keyBindRight, strafeRight);
            press(mc.gameSettings.keyBindLeft, !strafeRight);
            press(mc.gameSettings.keyBindJump, true);
        } else {
            press(mc.gameSettings.keyBindRight, false);
            press(mc.gameSettings.keyBindLeft, false);
        }
        if (!bossMode && stuckTicks > 80) {
            ignored = t;       // give up on this mob for 10 seconds
            ignoreTicks = 200;
            stuckTicks = 0;
        }

        if (attackDelay == 0 && reach <= 3.0) {
            mc.thePlayer.swingItem();
            mc.playerController.attackEntity(mc.thePlayer, t);
            attackDelay = bossMode ? ATTACK_DELAYS[delayIdx] : 3; // ticks between hits
        }

        // Travel: teleport toward a far target. Aim for one tick first so the server has the right angle.
        if (aotvDelay == 0 && reach > AOTV_DISTANCE && findSlot(AOTV) >= 0
                && groundAhead(mc.thePlayer.rotationYaw, 11.0, 10)) {
            if (aotvAimed) {
                useItem(AOTV);
                aotvAimed = false;
                aotvDelay = AOTV_COOLDOWN;
                stuckTicks = 0;
            } else {
                aotvAimed = true;
            }
        } else {
            aotvAimed = false;
        }

        // Sword right-click ability (skipped if the description mentions a teleport)
        if (slot >= 0 && swordDelay == 0 && reach <= SWORD_ABILITY_RANGE
                && hasAbility(mc.thePlayer.inventory.getStackInSlot(slot), RIGHT_CLICK_TEXT)) {
            swordDelay = SWORD_ABILITY_COOLDOWN;
            useSlot(slot);
        }
        // Armor sneak ability: hold sneak for a moment
        if (sneakDelay == 0 && sneakTicks == 0 && reach <= SWORD_ABILITY_RANGE && hasSneakArmor()) {
            sneakDelay = SNEAK_COOLDOWN;
            sneakTicks = SNEAK_TICKS;
        }

        // Ice Spray Wand freezes the target
        if (iceDelay == 0 && reach <= 8.0) {
            iceDelay = ICE_COOLDOWN;
            useItem(ICE_WAND);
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

    /** Runs away from the nearest enemy, but never toward an edge. */
    private void retreat() {
        release();
        EntityLivingBase threat = nearestMob(mc.thePlayer, 12.0);
        if (threat == null) return;
        double rx = threat.posX - mc.thePlayer.posX;
        double rz = threat.posZ - mc.thePlayer.posZ;
        float yaw = (float) Math.toDegrees(Math.atan2(rz, rx)) - 90F + 180F;
        mc.thePlayer.rotationYaw = yaw;
        if (groundAhead(yaw, 1.2, 4)) {
            press(mc.gameSettings.keyBindForward, true);
            press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally);
        }
    }

    /** True if there is a solid block within `depth` blocks below the spot `dist` blocks ahead (no void). */
    private boolean groundAhead(double yaw, double dist, int depth) {
        double rad = Math.toRadians(yaw);
        double x = mc.thePlayer.posX - Math.sin(rad) * dist;
        double z = mc.thePlayer.posZ + Math.cos(rad) * dist;
        int by = (int) Math.floor(mc.thePlayer.posY);
        for (int i = 0; i <= depth; i++) {
            if (!mc.theWorld.isAirBlock(new BlockPos(x, by - i, z))) return true;
        }
        return false;
    }

    private void heal() {
        healDelay = 140; // about 7 seconds; match your wand's heal duration
        if (!useItem(HEAL_ITEM)) { say("No healing item in hotbar"); healDelay = 200; }
    }

    /** Right-clicks the hotbar item whose name contains the given text. */
    private boolean useItem(String part) {
        int slot = findSlot(part);
        return slot >= 0 && useSlot(slot);
    }

    private boolean useSlot(int slot) {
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
        return !name.contains(HEAL_ITEM) && !name.contains(FIRE_WAND) && !name.contains(ORB) && !name.contains(AOTV) && !name.contains(ICE_WAND);
    }

    /** True if the item's description has the marker (like RIGHT CLICK) and no teleport. */
    private boolean hasAbility(ItemStack s, String marker) {
        if (s == null) return false;
        List<String> lines = s.getTooltip(mc.thePlayer, false);
        boolean found = false;
        for (String l : lines) {
            String t = StringUtils.stripControlCodes(l).toUpperCase();
            if (t.contains("TELEPORT")) return false;
            if (t.contains(marker)) found = true;
        }
        return found;
    }

    private boolean hasSneakArmor() {
        for (ItemStack piece : mc.thePlayer.inventory.armorInventory) {
            if (hasAbility(piece, SNEAK_TEXT)) return true;
        }
        return false;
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

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void release() {
        press(mc.gameSettings.keyBindForward, false);
        press(mc.gameSettings.keyBindJump, false);
        press(mc.gameSettings.keyBindLeft, false);
        press(mc.gameSettings.keyBindRight, false);
        press(mc.gameSettings.keyBindSneak, false);
        sneakTicks = 0;
    }

    private void say(String msg) {
        mc.thePlayer.addChatMessage(new ChatComponentText("[AutoSlayer] " + msg));
    }
}
