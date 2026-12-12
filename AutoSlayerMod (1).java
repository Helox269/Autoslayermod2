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
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    // Dodge at boss health: fill in the boss HP percent where its big attack happens, like {75, 50, 25}.
    // Put each number a few percent ABOVE where you see the attack, so you start running before it lands.
    private static final int[] BOSS_ESCAPE_PERCENT = {};
    private static final int LEARN_MIN_HITS = 2;                 // big hits seen at the same boss HP before it is trusted
    private static final int LEARN_LEAD = 3;                      // start running this many % of boss HP before the learned spot
    private static final float TANK_MARGIN = 0.15F;            // stay and fight if your health beats the biggest hit by this much
    private static final int COUNTER_TICKS = 60;                  // all-out attack time after a dodge (60 = 3 seconds)
    private static final int SIG_WINDOW = 40;                    // ticks before a big hit that count as "just before it" (40 = 2 seconds)
    private static final int SIG_MIN_HITS = 2;                    // times a sign must be followed by a big hit to be trusted
    private static final int ESCAPE_TICKS = 60;                   // how long to run away (60 = 3 seconds)
    private static final Pattern HP_PATTERN = Pattern.compile("([0-9][0-9.,]*[KkMmBb]?)/([0-9][0-9.,]*[KkMmBb]?)");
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
    private int swordDelay, sneakDelay, sneakTicks, iceDelay, panicTicks, hpIdx, strafeTicks;
    private boolean dodgeRight;
    private double lastBossFrac = 1.0;
    private int escapeTicks, counterTicks;
    private float bigHitSize; // biggest hit the boss has done, as a share of your health
    // Pattern learning: signs seen just before big hits (teleport, swing, scream, name tag or chat changes)
    private final Map<String, int[]> sig = new HashMap<String, int[]>();      // sign -> {times seen, times followed by a big hit}
    private final Map<String, Long> recentSig = new HashMap<String, Long>();  // sign -> last tick seen this fight
    private final int[] intervalCounts = new int[61];                         // seconds between big hits
    private long lastHitTick, nextDodgeTick;
    private double bpx, bpz;
    private boolean bSwing, bScream;
    private String lastTags = "";
    private final int[] hitCounts = new int[21]; // big hits taken, per 5% step of boss HP
    private final boolean[] hitSeen = new boolean[21];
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
            if (inFight) {
                float peak = 0;
                for (float h : hpHist) peak = Math.max(peak, h);
                bigHitSize = Math.max(bigHitSize, peak / Math.max(1F, mc.thePlayer.getMaxHealth()));
                learn(true);
            }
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
            onBigHit((hpOld - hpNow) / mc.thePlayer.getMaxHealth());
        }
        if (swordDelay > 0) swordDelay--;
        if (iceDelay > 0) iceDelay--;
        if (counterTicks > 0) counterTicks--;
        if (sneakDelay > 0) sneakDelay--;
        if (sneakTicks > 0) {
            press(mc.gameSettings.keyBindSneak, true);
            if (--sneakTicks == 0) press(mc.gameSettings.keyBindSneak, false);
        }
        if (inFight) minFrac = Math.min(minFrac, mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth());
        if (dungeonMode && handleDungeon()) return;

        if (escapeTicks > 0) {
            escapeTicks--;
            retreat();
            if (escapeTicks == 0) { // the attack has passed: counter-attack with everything
                counterTicks = COUNTER_TICKS;
                wandDelay = 0;
                iceDelay = 0;
                swordDelay = 0;
                say("Counter-attack!");
            }
            return;
        }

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
                lastBossFrac = 1.0;
                Arrays.fill(hitSeen, false);
                lastHitTick = 0;
                nextDodgeTick = 0;
                recentSig.clear();
                bpx = 0;
                bpz = 0;
                lastTags = "";
                fightStart = tickCounter;
                minFrac = mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth();
            } else if (inFight) {
                learn(false);
            }
        }

        if (bossMode && boss != null) {
            checkBossThresholds(boss);
            watchBoss(boss);
            if (nextDodgeTick > 0 && tickCounter >= nextDodgeTick) { // learned hit rhythm
                int iv = bestInterval();
                nextDodgeTick = iv > 0 ? tickCounter + iv * 20L : 0;
                predictedAttack("Timed attack coming");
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
        String msg = StringUtils.stripControlCodes(e.message.getUnformattedText());
        if (dungeonMode && msg.contains(RUN_END_TEXT)) {
            runFinished = true;
        }
        if (bossMode) {
            String key = norm(msg);
            if (!key.isEmpty()) signal("CHAT:" + key);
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
                : escapeTicks > 0 ? "Dodging" : counterTicks > 0 ? "Counter-attack"
                : bossMode ? "Boss fight" : "Farming";
        String what = dungeonMode ? "Dungeon " + FLOORS[floorIdx] : NAMES[type];
        mc.fontRendererObj.drawStringWithShadow("AutoSlayer ON: " + what + " | " + state, HUD_X, HUD_Y, 0x55FF55);
        mc.fontRendererObj.drawStringWithShadow("Heal at " + Math.round(healBelow * 100) + "% | hit every "
                + ATTACK_DELAYS[delayIdx] + " ticks", HUD_X, HUD_Y + 10, 0xFFFFFF);
        if (bossMode) {
            StringBuilder learned = new StringBuilder();
            for (int b = 1; b <= 19; b++) if (hitCounts[b] >= LEARN_MIN_HITS) learned.append(b * 5).append("% ");
            mc.fontRendererObj.drawStringWithShadow("Boss HP " + Math.round(lastBossFrac * 100) + "%"
                    + (learned.length() > 0 ? " | dodges at " + learned : "")
                    + " | boss hit " + Math.round(bigHitSize * 100) + "% | signs " + knownSigns() + (bestInterval() > 0 ? " | every " + bestInterval() + "s" : ""),
                    HUD_X, HUD_Y + 30, 0xFF5555);
        }
        mc.fontRendererObj.drawStringWithShadow("Bosses " + bossKills + " | Deaths " + deaths, HUD_X, HUD_Y + 20, 0xFFFFFF);
    }

    /** Called when a boss fight ends (or you die): adjusts healing and attack speed for the next one. */
    private void learn(boolean died) {
        long ticks = tickCounter - fightStart;
        inFight = false;
        if (died) { // a death with no big hit noted this fight still tells us where it hurts
            boolean any = false;
            for (boolean x : hitSeen) any |= x;
            if (!any) onBigHit(0F);
        }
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
            StringBuilder hits = new StringBuilder();
            for (int i = 0; i < hitCounts.length; i++) hits.append(i > 0 ? "," : "").append(hitCounts[i]);
            pr.setProperty("hits", hits.toString());
            StringBuilder iv = new StringBuilder();
            for (int i = 0; i < intervalCounts.length; i++) iv.append(i > 0 ? "," : "").append(intervalCounts[i]);
            pr.setProperty("iv", iv.toString());
            pr.setProperty("bigHit", String.valueOf(bigHitSize));
            int n = 0;
            for (Map.Entry<String, int[]> en : sig.entrySet()) {
                if (en.getValue()[1] > 0 && n < 100) {
                    pr.setProperty("sig" + n, en.getKey().replace("|", "/") + "|" + en.getValue()[0] + "|" + en.getValue()[1]);
                    n++;
                }
            }
            pr.setProperty("sigCount", String.valueOf(n));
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
            String[] hits = pr.getProperty("hits", "").split(",");
            for (int i = 0; i < hitCounts.length && i < hits.length; i++) hitCounts[i] = Integer.parseInt(hits[i].trim());
            bigHitSize = Float.parseFloat(pr.getProperty("bigHit", "0"));
            String[] iv = pr.getProperty("iv", "").split(",");
            for (int i = 0; i < intervalCounts.length && i < iv.length; i++) intervalCounts[i] = Integer.parseInt(iv[i].trim());
            int n = Integer.parseInt(pr.getProperty("sigCount", "0"));
            for (int i = 0; i < n; i++) {
                String[] parts = pr.getProperty("sig" + i, "").split("\\|");
                if (parts.length >= 3) sig.put(parts[0], new int[] {Integer.parseInt(parts[1]), Integer.parseInt(parts[2])});
            }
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
        } else if (bossMode && reach <= 5.0) {
            // Dodge: keep circling the boss, and switch direction right after you get hit
            if (mc.thePlayer.hurtTime > 0 && mc.thePlayer.hurtTime == mc.thePlayer.maxHurtTime) strafeTicks = 0;
            if (--strafeTicks <= 0) {
                strafeTicks = 8 + (int) (Math.random() * 12);
                dodgeRight = !dodgeRight;
            }
            if (!groundAhead(mc.thePlayer.rotationYaw + (dodgeRight ? 90 : -90), 1.2, 4)) dodgeRight = !dodgeRight;
            press(mc.gameSettings.keyBindRight, dodgeRight);
            press(mc.gameSettings.keyBindLeft, !dodgeRight);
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
            attackDelay = counterTicks > 0 ? 1 : (bossMode ? ATTACK_DELAYS[delayIdx] : 3); // ticks between hits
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

    /** Called on every big hit: remembers the boss HP, the timing and the signs just before it. */
    private void onBigHit(float drop) {
        bigHitSize = Math.max(bigHitSize, drop);
        recordBigHit();
        long dt = (tickCounter - lastHitTick) / 20;
        if (lastHitTick > 0 && dt >= 3 && dt <= 60) {
            intervalCounts[(int) dt]++;
            if (intervalCounts[(int) dt] == LEARN_MIN_HITS) say("Learned: boss hits about every " + dt + "s");
        }
        lastHitTick = tickCounter;
        int iv = bestInterval();
        nextDodgeTick = iv > 0 ? tickCounter + iv * 20L - 40 : 0; // start running 2 seconds early
        for (Map.Entry<String, Long> en : recentSig.entrySet()) {
            if (tickCounter - en.getValue() <= SIG_WINDOW) {
                int[] st = sig.get(en.getKey());
                if (st != null) st[1]++;
            }
        }
        saveLearning();
    }

    /** The usual number of seconds between big hits (neighbouring seconds count together), or 0. */
    private int bestInterval() {
        int best = 0, bestSum = 0;
        for (int b = 3; b <= 60; b++) {
            int sum = intervalCounts[b] + (b > 3 ? intervalCounts[b - 1] : 0) + (b < 60 ? intervalCounts[b + 1] : 0);
            if (sum > bestSum) { bestSum = sum; best = b; }
        }
        return bestSum >= LEARN_MIN_HITS ? best : 0;
    }

    /** A sign was seen. If this sign has often come right before big hits, run now. */
    private void signal(String key) {
        Long last = recentSig.get(key);
        boolean fresh = last == null || tickCounter - last > 20;
        recentSig.put(key, tickCounter);
        int[] st = sig.get(key);
        if (st == null) {
            if (sig.size() > 300) return;
            st = new int[2];
            sig.put(key, st);
        }
        if (!fresh) return;
        st[0]++;
        if (st[1] >= SIG_MIN_HITS && st[1] * 10 >= st[0] * 6 && escapeTicks == 0) {
            predictedAttack("Known attack sign");
        }
    }

    private int knownSigns() {
        int n = 0;
        for (int[] st : sig.values()) if (st[1] >= SIG_MIN_HITS && st[1] * 10 >= st[0] * 6) n++;
        return n;
    }

    /** Looks for signs from the boss each tick. */
    private void watchBoss(EntityLivingBase boss) {
        double moved = Math.abs(boss.posX - bpx) + Math.abs(boss.posZ - bpz);
        if (bpx != 0 && moved > 4) signal("TELEPORT");
        bpx = boss.posX;
        bpz = boss.posZ;
        boolean sw = boss.isSwingInProgress;
        if (sw && !bSwing) signal("SWING");
        bSwing = sw;
        if (boss instanceof EntityEnderman) {
            boolean sc = ((EntityEnderman) boss).isScreaming();
            if (sc && !bScream) signal("SCREAM");
            bScream = sc;
        }
        String tags = tagText(boss);
        if (!tags.equals(lastTags)) {
            lastTags = tags;
            signal("TAG:" + tags);
        }
    }

    private String tagText(EntityLivingBase boss) {
        TreeSet<String> set = new TreeSet<String>();
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en == boss || !en.hasCustomName() || en.getDistanceToEntity(boss) > 4) continue;
            String t = norm(StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText()));
            if (!t.isEmpty()) set.add(t);
        }
        String out = set.toString();
        return out.length() > 80 ? out.substring(0, 80) : out;
    }

    /** Text without numbers, so "HP 5M/6M" and "HP 4M/6M" look the same. */
    private String norm(String t) {
        t = t.replaceAll("[0-9.,/%:|]", "").trim();
        return t.length() > 60 ? t.substring(0, 60) : t;
    }

    /** Watches the boss health and runs away when it passes one of BOSS_ESCAPE_PERCENT. */
    private void checkBossThresholds(EntityLivingBase boss) {
        double f = bossFraction(boss);
        if (f < 0) return;
        for (int th : BOSS_ESCAPE_PERCENT) tryEscape(th, f);
        for (int b = 1; b <= 19; b++) {
            if (hitCounts[b] >= LEARN_MIN_HITS) tryEscape(b * 5 + LEARN_LEAD, f); // learned spots
        }
        lastBossFrac = f;
    }

    /** An attack is expected soon: tank it if your health is high enough, otherwise heal and run. */
    private void predictedAttack(String why) {
        float frac = mc.thePlayer.getHealth() / mc.thePlayer.getMaxHealth();
        if (bigHitSize > 0 && frac >= bigHitSize + TANK_MARGIN) {
            say(why + ": enough health to take it, attacking");
            return;
        }
        escapeTicks = ESCAPE_TICKS;
        if (healDelay == 0) heal();
        say(why + ", dodging");
    }

    private void tryEscape(int th, double f) {
        if (lastBossFrac * 100 > th && f * 100 <= th) {
            predictedAttack("Boss at " + th + "%");
        }
    }

    /** Remembers the boss HP step where you just took a big hit. */
    private void recordBigHit() {
        int b = (int) Math.round(lastBossFrac * 100 / 5.0);
        if (b < 1 || b > 19 || hitSeen[b]) return; // ignore the very start of the fight
        hitSeen[b] = true;
        hitCounts[b]++;
        if (hitCounts[b] == LEARN_MIN_HITS) say("Learned: boss hits hard near " + (b * 5) + "% HP");
        saveLearning();
    }

    /** Boss health from 0 to 1: read from the "cur/max" text on its name tags, else from the mob's own health. */
    private double bossFraction(EntityLivingBase boss) {
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!en.hasCustomName() || en.getDistanceToEntity(boss) > 4) continue;
            Matcher m = HP_PATTERN.matcher(StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText()));
            if (m.find()) {
                try {
                    double max = parseNum(m.group(2));
                    if (max > 0) return Math.min(1.0, parseNum(m.group(1)) / max);
                } catch (NumberFormatException ignored) { }
            }
        }
        return boss.getMaxHealth() > 0 ? boss.getHealth() / boss.getMaxHealth() : -1;
    }

    private double parseNum(String t) {
        t = t.replace(",", "");
        double mult = 1;
        char c = Character.toUpperCase(t.charAt(t.length() - 1));
        if (c == 'K') mult = 1e3; else if (c == 'M') mult = 1e6; else if (c == 'B') mult = 1e9;
        if (mult > 1) t = t.substring(0, t.length() - 1);
        return Double.parseDouble(t) * mult;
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
