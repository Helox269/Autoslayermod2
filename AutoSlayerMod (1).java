package com.example.autoslayer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.item.EntityFallingBlock;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntityBlaze;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.monster.EntitySpider;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityBeacon;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ScreenShotHelper;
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
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.net.HttpURLConnection;
import java.net.URL;

@Mod(modid = "autoslayer", version = "2.2", clientSideOnly = true)
public class AutoSlayerMod {
    // Settings
    private static final Class<?>[] MOBS = {
        EntityZombie.class, EntitySpider.class, EntityWolf.class, EntityEnderman.class, EntityBlaze.class
    };
    private static final String[] NAMES = {"Zombie", "Spider", "Wolf", "Enderman", "Blaze"};
    private static final String[] BOSS_NAMES = {
        "Revenant Horror", "Tarantula Broodfather", "Sven Packmaster", "Voidgloom Seraph", "Inferno Demonlord"
    };
    private String healItem = "Wand of Atonement";  // part of your healing item's name
    private String fireWand = "Fire Veil Wand";      // part of your fire wand's name
    private String orbItem = "Mana Flux";                // part of your power orb's name
    private String aotvItem = "Aspect of the Void";    // part of your teleport item's name
    // Mini-bosses: comma-separated distinctive name PARTS from their overhead tags.
    // Configure these in config/autoslayer/settings.properties. They are targets to kill,
    // but are NOT the actual slayer boss and never update the real-boss tier/profile.
    private String minibossNames = "Voidling Devotee,Voidling Radical,Voidcrazed Maniac,Revenant Sycophant,Revenant Champion,Deformed Revenant,Atoned Champion,Atoned Revenant,Tarantula Vermin,Tarantula Beast,Mutant Tarantula,Pack Enforcer,Sven Follower,Sven Alpha,Flare Demon,Kindleheart Demon,Burningsoul Demon";
    // Auto quest: when the quest ends (boss killed, or failed after you die), take the SAME tier again
    private boolean autoQuest = true;
    // Quest command. "/call maddox" opens the slayer menu and the bot clicks through it by item names.
    // Other forms: "/slayer %s %d" (%s = slayer type, %d = tier) or "use:Maddox Batphone" (right-click that hotbar item). TEST it first!
    private String questCommand = "/call maddox";
    private int questTier = 4;                      // last known quest tier (read from the quest/boss name, e.g. "... IV")
    private boolean questActive = true;             // we believe a slayer quest is currently running
    private boolean questRequested;                 // command sent, waiting for the server to confirm
    private EntityLivingBase lastTarget;                // to count normal mob kills for the speed readout
    private int mobKills;
    private int mana = -1, maxMana = -1;                // read from the action bar
    private boolean debugItems = true;                  // say "Used <item>" in chat so you can check the timing
    private int questGuiTicks, questClickDelay;         // while > 0 the bot may click through the slayer menu
    private int questAttempts;                       // commands sent without a confirmation
    private long questRetryAt;                      // resend the command if no confirmation by then
    private double aotvDistance = 9.0;             // teleport when the target is farther than this
    private int aotvCooldown = 10;                  // ticks between teleports (20 = 1 second)
    private String iceWand = "Ice Spray Wand";      // part of your ice wand's name
    private String healPotion = "Healing";          // part of your backup healing potion's name
    private int healDelayTicks = 140;               // ticks the heal is considered active (140 = 7s)
    private int potionDelay;                        // ticks between backup-potion uses
    private int swapSwordDelay;                     // ticks between backup-sword swaps
    private int pendingRestoreSlot = -1;            // hotbar slot to restore after a utility item was used
    private int pendingRestoreTicks;
    private int idleTicks;                          // ticks spent with no target (anti-AFK drift)
    private int attackCount;                        // total boss attacks this session (jitter, blocking, W-tap)
    private int sprintResetTicks;                   // >0: W-tap, sprint dropped briefly
    private long lootUntilTick;                     // collect ground drops until this tick
    private int stopAfterKills, stopAfterDeaths, stopAfterMinutes;  // session limits, 0 = no limit
    private String webhookUrl = "";                 // Discord webhook for kills/deaths/stops, empty = off
    private boolean deathScreenshot = true;         // screenshot on death
    private String weaponItem = "";                 // optional custom weapon name part (for non-sword/non-axe weapons)
    private String ignoreLoot = "rotten flesh,bone,string,spider eye,cobblestone,arrow,ender pearl";
    private int maxConsecutiveDeaths = 3;           // auto-pause if you die this many times in a row (0 = off)
    private int consecutiveDeaths;
    private long lastNoHealAlertTick = -10000;
    private int beaconClickDelay;
    // v22: auto sell, scoreboard quest sync, dump key, stray menu closer
    private boolean autoSell = true;                    // sell the inventory when it is full (needs the sell menu: Booster Cookie)
    private String sellCommand = "/trades";             // opens the sell menu. "use:Item Name" right-clicks a hotbar item instead
    private int sellFreeSlots = 1;                      // sell when this many (or fewer) inventory slots are free
    private String sellProtect = "booster cookie,skyblock menu,pet,wither key,blood key,dungeon key";   // name parts that are NEVER sold
    private int sellGuiTicks, sellClickDelay, sellCount, sellFails, sellTotal, lastSellSlot = -1;
    private boolean sellOpened;
    private long sellRetryAt;
    private final Map<Integer, Integer> sellTries = new HashMap<Integer, Integer>();
    private String[] sellProtectParts = new String[0];
    private String sellProtectSource = null;
    private boolean syncTypeFromScoreboard = true;      // follow the slayer type shown on the scoreboard
    private boolean questSeenOnBoard;                   // the scoreboard has shown a "Slayer Quest" line at least once
    private int strayGuiTicks;
    private String lastActionBar = "";
    private final java.util.LinkedList<String> chatLog = new java.util.LinkedList<String>();
    private final KeyBinding dumpKey = new KeyBinding("Dump game text to file", Keyboard.KEY_G, "Auto Slayer");
    private int iceCooldown = 100;                  // ticks (100 = 5 seconds)
    private int wandCooldown = 100;                 // ticks (100 = 5 seconds)
    private int orbCooldown = 600;                  // ticks (600 = 30 seconds)
    // Dungeon loop: CHECK these on FakePixel, they are Hypixel's defaults
    private static final String[] FLOORS = {
        "catacombs_floor_one", "catacombs_floor_two", "catacombs_floor_three", "catacombs_floor_four",
        "catacombs_floor_five", "catacombs_floor_six", "catacombs_floor_seven",
        "master_catacombs_floor_one", "master_catacombs_floor_two", "master_catacombs_floor_three",
        "master_catacombs_floor_four", "master_catacombs_floor_five", "master_catacombs_floor_six",
        "master_catacombs_floor_seven"
    };
    private String joinCommand = "/joindungeon %s"; // %s = floor name
    private String dungeonText = "The Catacombs";   // shown on the scoreboard inside a dungeon
    private String runEndText = "Team Score";      // chat line when a run ends
    private static final String[] DUNGEON_BOSSES = {
        "bonzo", "scarf", "the professor", "livid", "sadan", "maxor", "storm", "goldor", "necron", "wither king"
    };
    private static final String[] DUNGEON_MINIS = {
        "shadow assassin", "lost adventurer", "angry archaeologist", "frozen adventurer", "king midas", "fels", "withermancer"
    };
    private boolean dungeonAutoReady = true;
    private boolean dungeonAutoStart = true;
    private boolean dungeonPickKeys = true;
    private boolean dungeonAutoFreeChest = true;
    private int dungeonRuns;
    private int dungeonReadyDelay;
    private boolean dungeonStarted;
    private int mortClickDelay, mortSearchTicks;
    private long dungeonRunStartMs, bestDungeonRunMs, lastDungeonRunMs;
    private int dungeonRushBonus;
    private int dungeonDeaths;
    private int lastDungeonRoomX = Integer.MIN_VALUE, lastDungeonRoomZ = Integer.MIN_VALUE;
    private int dungeonStallTicks, dungeonJoinRetries;
    private long lastDungeonHurtTick = -1000;
    private double lastDungeonHurtPosX, lastDungeonHurtPosZ;
    private final java.util.List<double[]> dungeonDangerSpots = new java.util.ArrayList<double[]>();
    private boolean needFreeChest;
    private int freeChestTicks, chestClickDelay;
    private BlockPos freeChestPos;
    private Entity activeKey;
    private int keyTicks, keyStuckTicks;
    private final java.util.Set<Integer> ignoredKeys = new java.util.HashSet<Integer>();
    private final java.util.Set<Integer> starredCache = new java.util.HashSet<Integer>();
    private final java.util.Set<Integer> dungeonMiniCache = new java.util.HashSet<Integer>();
    private final java.util.Set<Integer> dungeonNpcCache = new java.util.HashSet<Integer>();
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
    private static final float MANA_RESERVE = 0.25F;             // wands/orb/sword ability only above this share of your mana (the rest is kept for healing)
    private static final Pattern MANA_PATTERN = Pattern.compile("([0-9,]+)/([0-9,]+)\\S?\\s*Mana");
    private static final int HUD_X = 4, HUD_Y = 4;                // where the status text is drawn
    private static final float HEAL_BELOW = 0.6F;                 // heal under 60% health
    private static final double RANGE = 28.0;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final KeyBinding toggle = new KeyBinding("Toggle auto slayer", Keyboard.KEY_L, "Auto Slayer");
    private final KeyBinding next = new KeyBinding("Change slayer type", Keyboard.KEY_O, "Auto Slayer");
    private int type; // 0 = Zombie
    private boolean enabled, bossMode;
    private Object world;
    private int attackDelay, healDelay, wandDelay, orbDelay, itemUseDelay;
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
    private int delayIdx = 0;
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
    private boolean bSwing, bScream;
    private String lastTags = "";
    private final int[] hitCounts = new int[21]; // big hits taken, per 5% step of boss HP
    private final boolean[] hitSeen = new boolean[21];
    private final float[] hpHist = new float[20]; // health over the last second
    private int floorIdx, dungeonDelay;
    private boolean minibossMode;               // the current "boss" is actually a mini-boss: it gets its own memory profile
    private long lastMiniTick = -1000;          // last tick a mini-boss was seen (keeps its fight going briefly)
    private static final Pattern PET_TAG = Pattern.compile("\\[Lv\\s?\\d+\\].*'s\\s");   // "[Lv91] Name's Enderman" is a pet, never a target
    private final java.util.Set<Integer> petCache = new java.util.HashSet<Integer>();       // mob pets (never attacked)
    private final java.util.Set<Integer> foreignCache = new java.util.HashSet<Integer>();   // other players' slayer bosses (never attacked)
    private final java.util.Set<Integer> miniCache = new java.util.HashSet<Integer>(); // entity ids of tagged mini-bosses

    // ---- Boss brain: learns where the boss hurts you, how it moves, and what it does before big attacks ----
    private static final String[] STATES = {"CHASE", "RETREAT", "STILL", "DASH", "AIR", "TELEPORT", "CIRCLE"};
    private static final int S_CHASE = 0, S_RETREAT = 1, S_STILL = 2, S_DASH = 3, S_AIR = 4, S_TELEPORT = 5, S_CIRCLE = 6;
    private static final String[] SECTORS = {"front", "front-right", "right", "back-right", "back", "back-left", "left", "front-left"};
    private static final int CELLS = 24;                 // 8 directions around the boss x 3 distance bands
    private static final double DASH_MOVE = 1.8;         // blocks the boss covers in 3 ticks to count as a dash
    private static final double TELEPORT_MOVE = 4.0;     // blocks in 3 ticks to count as a teleport
    private static final int STILL_TICKS = 10;           // boss standing still this long = winding up
    private static final int GOAL_REFRESH = 40;          // re-pick the best place to stand every 2 seconds
    private static final double PRIOR_TIME = 200.0;      // how much a new spot is trusted before real data (ticks)
    private static final int MIN_MEMORY_TICKS = 600;     // boss time needed before positioning follows memory
    private final KeyBinding infoKey = new KeyBinding("Show learned strategy", Keyboard.KEY_H, "Auto Slayer");
    private final double[] cellDmg = new double[CELLS];   // damage taken (share of max health) per spot
    private final double[] cellTime = new double[CELLS];  // ticks spent per spot
    private final double[] stateDmg = new double[7];      // damage taken while the boss was in each movement state
    private final double[] stateTicks = new double[7];
    private final int[] trans = new int[49];              // movement state -> next state counts
    // Second-order Markov memory: (previous state, current state) -> next state.
    // This catches sequences such as STILL -> DASH -> TELEPORT, not just isolated moves.
    private final int[] seqTrans = new int[7 * 7 * 7];
    private int predictedState = -1;
    private long lastSequencePrediction = -1000;
    private final double[] bxHist = new double[4], bzHist = new double[4];
    private int bState = S_CIRCLE, prevState = S_CIRCLE, stateAge, lastEvent = -1;
    private int airTicks, stillTicks, histN, lastCell, goalCell = -1, goalTicks;
    private double bpy, relAngle, radialAvg;
    private float lastHp = -1F;
    private long totalFightTicks;
    private String profileKey = "";
    // Death post-mortem: what the bot changes about its own play after dying to a boss
    private int caution, winStreak, dmgIdx, escapeExtra;
    private float tankExtra;
    private boolean kiteNoHeal;
    private long lastPredictTick = -1000, lastTankTick = -1000;
    private final double[] phaseCare = new double[4];            // extra healing margin per quarter of boss health
    private final double[] cellPenalty = new double[CELLS];      // spots to avoid, set by deaths
    private final double[] fightCellDmg = new double[CELLS];     // damage per spot in the current fight
    private final double[] fightPhaseDmg = new double[4];
    private final double[] dmgHist = new double[60];             // damage taken in each of the last 3 seconds
    private final List<String> deathLog = new ArrayList<String>();
    // v2 extras
    private boolean autoRespawn = true, showHud = true, pickBeacons = true;
    private BlockPos activeBeacon;
    private int beaconTicks, beaconStuckTicks;
    private long beaconScanTick = -1;
    private boolean laser66Done, laser33Done;
    private final java.util.Set<BlockPos> ignoredBeacons = new java.util.HashSet<BlockPos>();
    private int errorStreak, sessionKills;
    private boolean deathHandled;          // the death was already processed (the death screen lasts many ticks)
    private int closeGuiDelay, guiOpenTicks;
    private long sessionStart, sessionFightTicks, respawnAtMs, dungeonCheckAt, tagScanTick = -1;
    private boolean inDungeonCache;
    private EntityLivingBase cachedBoss;
    private EntityLivingBase cachedMiniboss;
    // v3 upgraded prediction & continuous learning
    private int dodgeLeadTicks = 0;           // adapts every fight: dodge earlier if hits still land, tighter if clean
    private int cleanDodgeStreak = 0;
    private double dodgeDmgTaken = 0;
    private boolean wasDodging = false;
    private double currentThreat = 0.0;       // 0.0 to 1.0 live threat meter
    private int gazeLockTicks = 0;            // ticks the boss has been staring directly at you
    private double lastBossSpeed = 0.0;
    private long lastTelegraphDodge = -1000;
    private double tagFrac = -1;
    // Absolute boss-HP learning for attacks tied to a fixed health value (e.g. T4 Voidgloom near 76M).
    private double tagHp = -1, tagMaxHp = -1, lastObservedBossHp = -1, learnedBurstHp = -1;
    private boolean learnedBurstTriggered;
    private String tagStr = "";
    private final Map<String, Boolean> abilityCache = new HashMap<String, Boolean>();
    // Chat from other players is not a boss sign ("[MVP+] Steve: hi"); boss lines start with [BOSS]
    private static final Pattern PLAYER_CHAT = Pattern.compile("^(Party > |Guild > |Co-op > |From |To )?(\\[[^\\]]{1,24}\\] ?)*[A-Za-z0-9_]{3,16}: ");

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        loadSettings();
        ClientRegistry.registerKeyBinding(toggle);
        ClientRegistry.registerKeyBinding(next);
        ClientRegistry.registerKeyBinding(dungeonKey);
        ClientRegistry.registerKeyBinding(floorKey);
        ClientRegistry.registerKeyBinding(infoKey);
        ClientRegistry.registerKeyBinding(dumpKey);
        // On a phone the game loses focus whenever you switch apps; the pause menu would then freeze the bot
        if (mc.gameSettings != null) mc.gameSettings.pauseOnLostFocus = false;
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent e) {
        if (mc.thePlayer == null) return;
        if (next.isPressed()) {
            type = (type + 1) % MOBS.length;
            bossMode = false;
            cachedBoss = null;
            cachedMiniboss = null;
            activeBeacon = null;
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
            cachedBoss = null;
            cachedMiniboss = null;
            activeBeacon = null;
            runFinished = false;
            needJoin = false;
            dungeonDelay = 0;
            escapeTicks = 0;
            panicTicks = 0;
            counterTicks = 0;
            activeKey = null;
            keyTicks = 0;
            keyStuckTicks = 0;
            ignoredKeys.clear();
            needFreeChest = false;
            freeChestPos = null;
            freeChestTicks = 0;
            dungeonStarted = false;
            mortClickDelay = 0;
            mortSearchTicks = 0;
            consecutiveDeaths = 0;
            beaconClickDelay = 0;
            release();
            dungeonStallTicks = 0;
            dungeonJoinRetries = 0;
            say("Dungeon loop " + (dungeonMode ? "ON, floor " + FLOORS[floorIdx] : "OFF"));
            if (dungeonMode) checkEquipment();
        }
        if (infoKey.isPressed()) showStrategy();
        if (dumpKey.isPressed()) dumpWorld();
        if (!toggle.isPressed()) return;
        dungeonMode = false;
        enabled = !enabled;
        bossMode = false;
        cachedBoss = null;
        cachedMiniboss = null;
        activeBeacon = null;
        activeKey = null;
        needFreeChest = false;
        freeChestPos = null;
        freeChestTicks = 0;
        escapeTicks = 0;
        panicTicks = 0;
        counterTicks = 0;
        questGuiTicks = 0;
        consecutiveDeaths = 0;
        beaconClickDelay = 0;
        world = mc.theWorld;
        if (enabled) snapshotExistingBeacons();
        release();
        say(enabled ? "ON" : "OFF");
        if (enabled) checkEquipment();
    }

    /** Main loop: runs 20 times a second. */
    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !enabled) return;
        try {
            tick();
            errorStreak = 0;
        } catch (Exception ex) {       // a bug in here must never crash the game
            ex.printStackTrace();
            release();
            if (++errorStreak <= 3 && mc.thePlayer != null) say("Error: " + ex + " (see the game log)");
            if (errorStreak >= 5) { enabled = false; if (mc.thePlayer != null) say("Stopped after repeated errors"); }
        }
    }

    private void tick() {
        if (mc.thePlayer == null || mc.theWorld == null) {   // loading screen between worlds
            if (!dungeonMode) enabled = false;
            return;
        }
        if (mc.theWorld != world) {
            Arrays.fill(hpHist, 0F);
            cachedBoss = null;
            cachedMiniboss = null;
            activeBeacon = null;
            activeKey = null;
            keyTicks = 0;
            keyStuckTicks = 0;
            ignoredKeys.clear();
            needFreeChest = false;
            freeChestPos = null;
            freeChestTicks = 0;
            dungeonStarted = false;
            mortClickDelay = 0;
            mortSearchTicks = 0;
            escapeTicks = 0;
            panicTicks = 0;
            counterTicks = 0;
            if (!dungeonMode) { enabled = false; release(); return; }
            world = mc.theWorld;
        }
        if (sessionStart == 0) sessionStart = System.currentTimeMillis();
        if (mc.thePlayer.getHealth() <= 0) {
            if (!deathHandled) {   // the death screen lasts many ticks: learn from the death only once
                deathHandled = true;
                boolean wasFight = inFight;
                if (dungeonMode) recordDungeonMistake(true);
                // Only learn from the death (and only fail the quest) if we actually died NEAR our
                // boss. Dying to a random mob/trap while a boss tag exists must not rewrite its memory.
                boolean nearBoss = wasFight && cachedBoss != null && !cachedBoss.isDead
                        && mc.thePlayer.getDistanceToEntity(cachedBoss) < 20.0;
                if (nearBoss || (wasFight && minibossMode)) {
                    float peak = 0;
                    for (float h : hpHist) peak = Math.max(peak, h);
                    bigHitSize = Math.max(bigHitSize, peak / Math.max(1F, mc.thePlayer.getMaxHealth()));
                    learn(true);
                }
                if (deathScreenshot) {   // a picture of the death screen beats any guess about the cause
                    try {
                        ScreenShotHelper.saveScreenshot(mc.mcDataDir, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    } catch (Throwable ignored) { }
                }
                Arrays.fill(hpHist, 0F);
                activeBeacon = null;
                if (nearBoss) {     // only a death in a boss fight fails the quest (the chat line also tells us)
                    questActive = false;
                    questRequested = false;
                }
            }
            if (!dungeonMode && !autoRespawn) enabled = false;
            release();
            long now = System.currentTimeMillis();
            if (autoRespawn && now >= respawnAtMs) { // click Respawn for you, retry every 2 seconds
                respawnAtMs = now + 2000;
                mc.thePlayer.respawnPlayer();
            }
            return;
        }
        deathHandled = false;
        if (mc.currentScreen instanceof GuiChest) {
            // The bot must never be stuck behind a menu it opened itself (loot screen, slayer menu that did not match)
            guiOpenTicks++;
            if (closeGuiDelay > 0 && --closeGuiDelay == 0) { closeChestGui(); return; }
            boolean botOpened = questGuiTicks > 0 || sellGuiTicks > 0 || questRequested || needFreeChest || closeGuiDelay > 0 || (dungeonMode && !dungeonStarted);
            if (botOpened && guiOpenTicks > 300) { closeChestGui(); return; }
        } else {
            guiOpenTicks = 0;
            closeGuiDelay = 0;
        }
        if (questGuiTicks > 0) { // the slayer menu is open because we asked for a quest: click through it
            if (mc.currentScreen instanceof GuiChest) { handleQuestGui(); return; }
            questGuiTicks--;
        }
        if (sellGuiTicks > 0) {   // auto sell: the sell menu is open (or we are waiting for it to open)
            if (mc.currentScreen instanceof GuiChest) { handleSellGui(); return; }
            if (--sellGuiTicks <= 0) endSellWaiting();
        }
        if (dungeonMode && dungeonAutoFreeChest && needFreeChest && mc.currentScreen instanceof GuiChest) {
            if (handleFreeChestGui()) return;
        }
        if (dungeonMode && dungeonAutoReady && mc.currentScreen instanceof GuiChest) {
            if (handleDungeonReadyGui()) return;
        }
        if (mc.currentScreen != null) {
            release();
            // a stray menu (pause menu, beacon, anvil, inventory) must never freeze the bot for good
            if (!(mc.currentScreen instanceof GuiChest) && ++strayGuiTicks > 60) { strayGuiTicks = 0; mc.displayGuiScreen(null); }
            return;
        }
        strayGuiTicks = 0;
        if (autoQuest && !dungeonMode && mc.thePlayer.getHealth() > 0
                && !questActive && (!questRequested || System.currentTimeMillis() >= questRetryAt)) {
            takeQuest();   // dead by a T4 boss -> T4 quest again, dead by T3 -> T3, and so on
        }
        if (attackDelay > 0) attackDelay--;
        if (healDelay > 0) healDelay--;
        if (wandDelay > 0) wandDelay--;
        if (orbDelay > 0) orbDelay--;
        if (ignoreTicks > 0) ignoreTicks--;
        if (aotvDelay > 0) aotvDelay--;
        if (itemUseDelay > 0) itemUseDelay--;
        if (potionDelay > 0) potionDelay--;
        if (swapSwordDelay > 0) swapSwordDelay--;
        // Restore the previously held hotbar slot 2 ticks after a utility item was used, so the
        // server's held-item-change packet can't overtake the use packet and fire the wrong item.
        if (pendingRestoreTicks > 0) {
            pendingRestoreTicks--;
            if (pendingRestoreTicks == 0 && pendingRestoreSlot >= 0 && pendingRestoreSlot < 9) {
                mc.thePlayer.inventory.currentItem = pendingRestoreSlot;
                pendingRestoreSlot = -1;
            }
        }
        tickCounter++;
        if (tickCounter % 600 == 0) abilityCache.clear();
        if (tickCounter % 20 == 0) {
            refreshMinibossCache();
            if (tickCounter % 40 == 0 && !dungeonMode) syncQuestFromScoreboard();
            if (stopAfterMinutes > 0 && sessionStart > 0
                    && System.currentTimeMillis() - sessionStart >= stopAfterMinutes * 60000L) {
                stopBot("time limit reached (" + stopAfterMinutes + "m)");   // stops even between fights
                return;
            }
        }
        float hpNow = mc.thePlayer.getHealth();
        float hpOld = hpHist[hpIdx];
        hpHist[hpIdx] = hpNow;
        hpIdx = (hpIdx + 1) % hpHist.length;
        if (dungeonMode && hpOld > 0 && hpNow < hpOld) {
            float dropFrac = (hpOld - hpNow) / Math.max(1F, mc.thePlayer.getMaxHealth());
            if (dropFrac >= 0.25F) {
                lastDungeonHurtTick = tickCounter;
                lastDungeonHurtPosX = mc.thePlayer.posX;
                lastDungeonHurtPosZ = mc.thePlayer.posZ;
                recordDungeonDangerSpot(mc.thePlayer.posX, mc.thePlayer.posZ, dropFrac);
            }
        }
        if (bossMode && panicTicks == 0 && hpOld > 0 && (hpOld - hpNow) / Math.max(1F, mc.thePlayer.getMaxHealth()) >= BURST_DROP) {
            panicTicks = 40; // 2 seconds of escaping
            healDelay = 0;
            say("Big hit! Escaping");
            onBigHit((hpOld - hpNow) / Math.max(1F, mc.thePlayer.getMaxHealth()));
        }
        if (swordDelay > 0) swordDelay--;
        if (iceDelay > 0) iceDelay--;
        if (counterTicks > 0) counterTicks--;
        if (sneakDelay > 0) sneakDelay--;
        if (sneakTicks > 0) {
            press(mc.gameSettings.keyBindSneak, true);
            if (--sneakTicks == 0) press(mc.gameSettings.keyBindSneak, false);
        }
        if (inFight) minFrac = Math.min(minFrac, mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()));
        if (dungeonMode && handleDungeon()) return;

        EntityLivingBase boss = findBoss();
        boolean mini = false;
        if (boss == null) {
            boss = findMiniboss();
            mini = boss != null;
        }
        if (minibossMode && tickCounter - lastMiniTick > 100) minibossMode = false; // its fight is over
        boolean targetChanged = (boss != null) != bossMode || (boss != null && mini != minibossMode);
        if (targetChanged) {
            if (inFight && bossMode) {
                learn(false);
            }
            bossMode = boss != null;
            minibossMode = mini;   // a real boss is never a mini-boss; a mini-boss gets its own learned strategy
            if (!bossMode) {       // fight over: drop any dodge or panic left from it
                escapeTicks = 0;
                panicTicks = 0;
                counterTicks = 0;
                nextDodgeTick = 0;
                activeBeacon = null;
                beaconTicks = 0;
                beaconStuckTicks = 0;
                ignoredBeacons.clear();
            }
            say(bossMode ? (mini ? "Mini-boss detected (separate memory; not the slayer boss)" : "Real slayer boss detected") : "Back to farming");
            if (bossMode) {
                inFight = true;
                lastBossFrac = 1.0;
                lastObservedBossHp = -1;
                learnedBurstTriggered = false;
                tagHp = tagMaxHp = -1;
                Arrays.fill(hitSeen, false);
                lastHitTick = 0;
                nextDodgeTick = 0;
                recentSig.clear();
                lastTags = "";
                fightStart = tickCounter;
                minFrac = mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth());
                lastHp = -1F;
                bState = S_CIRCLE;
                prevState = S_CIRCLE;
                lastEvent = -1;
                stateAge = 0;
                radialAvg = 0;
                airTicks = 0;
                stillTicks = 0;
                histN = 0;
                goalCell = -1;
                goalTicks = 0;
                Arrays.fill(fightCellDmg, 0);
                Arrays.fill(fightPhaseDmg, 0);
                Arrays.fill(dmgHist, 0);
                lastPredictTick = -1000;
                lastTankTick = -1000;
                wandDelay = 0;   // open the fight with everything off cooldown
                iceDelay = 0;
                swordDelay = 0;
                gazeLockTicks = 0;
                lastBossSpeed = 0.0;
                currentThreat = 0.0;
                dodgeDmgTaken = 0.0;
                wasDodging = false;
                lastTelegraphDodge = -1000;
                predictedState = -1;
                bSwing = false;
                bScream = false;
                tagScanTick = -1;
                activeBeacon = null;
                beaconTicks = 0;
                beaconStuckTicks = 0;
                laser66Done = false;
                laser33Done = false;
                snapshotExistingBeacons();
            }
        }
        if (mini) lastMiniTick = tickCounter;
        // Select memory only after scanning the boss tag: T3 and T4 must never share learned HP phases.
        ensureProfile();
        if (bossMode && boss != null) brainTick(boss); // watch it every tick, even while dodging or healing

        // Always check healing FIRST (both HP threshold AND incoming 1-second DPS spike)
        float curHpFrac = mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth());
        float hpThreshold = bossMode ? Math.min(0.9F, healLine() + 0.1F) : healBelow;
        float dpsDrop1s = hpOld > hpNow ? (hpOld - hpNow) / Math.max(1F, mc.thePlayer.getMaxHealth()) : 0F;
        boolean heavyIncoming = dpsDrop1s >= 0.22F && curHpFrac < 0.85F;
        if ((curHpFrac < hpThreshold || heavyIncoming) && healDelay == 0) {
            heal();
            itemUseDelay = 2;
            return;
        }

        // Priority: pick up the Yang Glyph / beacon thrown by the boss before it explodes.
        // Runs during any real boss fight OR anytime Enderman slayer (type == 3) is active,
        // so it still catches beacons even if the server's boss nametag format didn't trigger bossMode.
        if (pickBeacons && !dungeonMode && ((bossMode && !minibossMode) || type == 3)) {
            BlockPos beacon = findBossBeacon(boss != null ? boss : mc.thePlayer, bossMode && !minibossMode);
            if (beacon != null) {
                goToBeacon(beacon);
                return;
            }
        } else {
            activeBeacon = null;
        }

        // Dungeon priority: pick up Wither Keys & Blood Keys so doors open fast
        if (dungeonMode && dungeonPickKeys && !bossMode) {
            Entity key = findDungeonKey();
            if (key != null) {
                goToEntity(key);
                return;
            }
        } else {
            activeKey = null;
        }

        // After a boss dies its loot lands on the ground: walk over it before it despawns
        if (!bossMode && !dungeonMode && tickCounter < lootUntilTick) {
            Entity drop = nearestGroundItem(14.0);
            if (drop != null) {
                goToEntity(drop);
                return;
            }
        }

        if (escapeTicks > 0) {
            wasDodging = true;
            escapeTicks--;
            retreat();
            if (escapeTicks == 0) { // the attack has passed: evaluate dodge & counter-attack
                evaluateDodge();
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
            if (healDelay == 0) { heal(); itemUseDelay = 2; return; } // after a big hit: heal first, then run
            retreat();
            return;
        }
        if (bossMode && kiteNoHeal && healDelay > 0 && mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) < 0.55F) {
            if (potionDelay == 0 && useItem(healPotion)) { potionDelay = 60; itemUseDelay = 2; }
            retreat(); // learned from a death: do not trade blows while the heal is recharging
            return;
        }
        if (mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) < lowLine()) {
            if (healDelay > 0 && potionDelay == 0 && useItem(healPotion)) { potionDelay = 60; itemUseDelay = 2; }
            retreat(); // too low: run away while healing and regen bring you back up
            return;
        }

        if (bossMode && boss != null) {
            checkBossThresholds(boss);
            if (nextDodgeTick > 0 && tickCounter >= nextDodgeTick) { // learned hit rhythm
                int iv = bestInterval();
                nextDodgeTick = iv > 0 ? tickCounter + iv * 20L : 0;
                predictedAttack("Timed attack coming");
            }
        }

        if (!bossMode && sellDue() && mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) > 0.5F
                && nearestMob(mc.thePlayer, 4.5) == null) {   // inventory full and nothing is hitting us: sell now
            startSell();
            return;
        }
        EntityLivingBase target = bossMode ? boss : nearestMob(mc.thePlayer, RANGE);
        if (lastTarget != null && lastTarget != target && lastTarget.isDead && !bossMode) mobKills++;
        lastTarget = target;
        if (target == null) {
            release();
            if (dungeonMode && dungeonStarted && !needFreeChest && dungeonDelay == 0) {
                if (++dungeonStallTicks >= 900) { // 45s with no mobs/boss -> failed or stalled run recovery
                    dungeonStallTicks = 0;
                    if (++dungeonJoinRetries <= 3) {
                        needJoin = true;
                        say("Dungeon looks stalled (no targets for 45s), requeuing floor");
                    } else {
                        stopBot("dungeon stalled repeatedly");
                    }
                }
            }
            // Anti-AFK: a tiny rotation drift every ~30 idle seconds keeps the server from kicking you
            if (!dungeonMode && mc.currentScreen == null) {
                if (++idleTicks >= 600) {
                    idleTicks = 0;
                    mc.thePlayer.rotationYaw += (float) (Math.random() * 10.0 - 5.0);
                    mc.thePlayer.rotationPitch = (float) Math.max(-60.0, Math.min(60.0,
                            mc.thePlayer.rotationPitch + (Math.random() * 6.0 - 3.0)));
                }
            } else idleTicks = 0;
            return;
        }
        dungeonStallTicks = 0;
        dungeonJoinRetries = 0;
        fight(target);
    }

    /** Your boss is remembered until it dies, so the whole world is only scanned when it is missing. */
    private EntityLivingBase findBoss() {
        if (cachedBoss != null) {
            if (!cachedBoss.isDead && cachedBoss.getHealth() > 0 && cachedBoss.worldObj == mc.theWorld) return cachedBoss;
            cachedBoss = null;
        }
        if (tickCounter % 5 != 0) return null;
        cachedBoss = scanForBoss();
        return cachedBoss;
    }

    /** Finds your real slayer boss (or the active Catacombs floor boss in dungeon mode). */
    private EntityLivingBase scanForBoss() {
        if (dungeonMode) return scanForDungeonBoss();
        String me = mc.thePlayer.getName();
        String tag = "spawned by: " + me.toLowerCase();
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            String low = name.toLowerCase();
            // Never match player pets like "[Lv100] <you>'s Enderman" or mini-boss tags
            if (isMinibossTagged(name)) continue;
            if (low.contains(tag)) {
                EntityLivingBase boss = resolveTaggedMob(en, true);
                if (boss != null && !hasNearbyMinibossTag(boss) && !miniCache.contains(boss.getEntityId())) {
                    // Read tier from the boss's own overhead name tag if present
                    int t = findNearbyBossTier(boss);
                    if (t > 0) questTier = t;
                    return boss;
                }
            }
        }
        return null;
    }

    /** True if any armor stand stacked near this mob has a mini-boss name. */
    private boolean hasNearbyMinibossTag(EntityLivingBase mob) {
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            if (Math.abs(en.posY - mob.posY) > 4.0) continue;
            if (Math.hypot(en.posX - mob.posX, en.posZ - mob.posZ) > 2.5) continue;
            String raw = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (isMinibossTagged(raw)) return true;
        }
        return false;
    }

    /** Checks nearby armor stands for the real slayer boss name and returns its Roman tier if found. */
    private int findNearbyBossTier(EntityLivingBase mob) {
        String expected = BOSS_NAMES[type].toLowerCase();
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            if (Math.abs(en.posY - mob.posY) > 4.0) continue;
            if (Math.hypot(en.posX - mob.posX, en.posZ - mob.posZ) > 2.5) continue;
            String raw = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            String low = raw.toLowerCase();
            if (low.contains(expected) || (type == 0 && low.contains("atoned horror"))) {
                int t = romanTier(raw);
                if (t > 0) return t;
            }
        }
        return -1;
    }

    private EntityLivingBase resolveTaggedMob(Entity tag) {
        return resolveTaggedMob(tag, false);
    }

    /** The mob a name tag belongs to: closest mob of the right class standing directly under the tag. */
    private EntityLivingBase resolveTaggedMob(Entity tag, boolean strictBoss) {
        EntityLivingBase best = null;
        double bestScore = Double.MAX_VALUE;
        Class<?> kind = dungeonMode ? EntityMob.class : MOBS[type];
        double maxHd = strictBoss ? 2.5 : 3.5;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityLivingBase) || !kind.isInstance(en) || en.isDead) continue;
            if (((EntityLivingBase) en).getHealth() <= 0) continue;
            if (Math.abs(en.posY - tag.posY) > 3.5) continue;
            double hd = Math.hypot(en.posX - tag.posX, en.posZ - tag.posZ);
            if (hd > maxHd) continue;
            if (petCache.contains(en.getEntityId()) || foreignCache.contains(en.getEntityId())) continue;
            if (!strictBoss && en == ignored && ignoreTicks > 0) continue;
            if (strictBoss && miniCache.contains(en.getEntityId())) continue;
            // tie-break toward higher max health: the boss is always the beefier mob under its own tag
            double score = hd - Math.min(((EntityLivingBase) en).getMaxHealth(), 5000.0) * 0.0002;
            if (score < bestScore) { bestScore = score; best = (EntityLivingBase) en; }
        }
        return best;
    }

    /** A mini-boss name tag carries one of the configured name parts (case-insensitive). */
    private String[] miniParts = new String[0];
    private String miniPartsSource = null;

    private boolean isMinibossTagged(String name) {
        if (minibossNames == null || minibossNames.isEmpty() || name == null) return false;
        if (!minibossNames.equals(miniPartsSource)) { // rebuild only when the setting changes
            miniPartsSource = minibossNames;
            String[] raw = minibossNames.split(",");
            for (int i = 0; i < raw.length; i++) raw[i] = raw[i].trim().toLowerCase();
            miniParts = raw;
        }
        String low = name.toLowerCase();
        for (String part : miniParts) {
            if (!part.isEmpty() && low.contains(part)) return true;
        }
        return false;
    }

    /** Finds a mini-boss by the name tag parts configured in settings.properties. */
    private EntityLivingBase findMiniboss() {
        if (dungeonMode || minibossNames.isEmpty()) {
            cachedMiniboss = null;
            return null;
        }
        if (cachedMiniboss != null) {
            if (!cachedMiniboss.isDead && cachedMiniboss.getHealth() > 0 && cachedMiniboss.worldObj == mc.theWorld) {
                return cachedMiniboss;
            }
            cachedMiniboss = null;
        }
        if (tickCounter % 5 != 0) return null;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (!isMinibossTagged(name)) continue;
            EntityLivingBase mb = resolveTaggedMob(en);
            if (mb != null) {
                cachedMiniboss = mb;
                return mb;
            }
        }
        return null;
    }

    /** Re-scans name tags every second: which mobs are mini-bosses, pets, or other players' bosses. */
    private void refreshMinibossCache() {
        miniCache.clear();
        petCache.clear();
        foreignCache.clear();
        starredCache.clear();
        dungeonMiniCache.clear();
        dungeonNpcCache.clear();
        String me = mc.thePlayer.getName().toLowerCase();
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (PET_TAG.matcher(name).find()) {
                // a pet that is a real mob carries the tag itself (pets made of armor stands are not targets anyway)
                if (en instanceof EntityLivingBase && !(en instanceof EntityArmorStand)) petCache.add(en.getEntityId());
                continue;
            }
            String low = name.toLowerCase();
            if (low.contains("spawned by:") && !low.contains(me)) {
                EntityLivingBase other = resolveTaggedMob(en, true);   // somebody else's boss: you cannot hurt it
                if (other != null) foreignCache.add(other.getEntityId());
                continue;
            }
            if (dungeonMode) {
                boolean starred = name.contains("\u272f") || name.contains("\u2605");
                boolean dMini = isDungeonMiniName(low);
                if (starred || dMini) {
                    EntityLivingBase dm = resolveDungeonMob(en);
                    if (dm != null) {
                        int id = dm.getEntityId();
                        if (starred) starredCache.add(id);
                        if (dMini) dungeonMiniCache.add(id);
                        if (dm instanceof EntityPlayer) dungeonNpcCache.add(id);
                    }
                }
                continue;
            }
            if (minibossNames.isEmpty() || !isMinibossTagged(name)) continue;
            EntityLivingBase mb = resolveTaggedMob(en);
            if (mb != null) miniCache.add(mb.getEntityId());
        }
    }

    /** Nearest mob of the right kind. In dungeons, weaker mobs count as closer so they die first (fewer attackers). */
    private EntityLivingBase nearestMob(Entity from, double range) {
        EntityLivingBase best = null;
        double bestScore = range;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en == mc.thePlayer || !(en instanceof EntityLivingBase) || en.isDead || ((EntityLivingBase) en).getHealth() <= 0) continue;
            if (dungeonMode) {
                boolean isDungeonTarget = (en instanceof EntityMob) || dungeonNpcCache.contains(en.getEntityId());
                if (!isDungeonTarget) continue;
            } else {
                if (!MOBS[type].isInstance(en)) continue;
            }
            if (Math.abs(en.posY - mc.thePlayer.posY) > 6) continue;
            if (!bossMode && en == ignored && ignoreTicks > 0) continue; // skip mobs we can't reach
            if (petCache.contains(en.getEntityId()) || foreignCache.contains(en.getEntityId())) continue; // pets and other players' bosses
            double d = from.getDistanceToEntity(en);
            if (d >= range) continue;
            EntityLivingBase lv = (EntityLivingBase) en;
            double score = d;
            if (dungeonMode && !bossMode) {
                double rushFactor = Math.max(0.45, 0.72 - 0.04 * Math.min(6, dungeonRuns + dungeonRushBonus));
                score = d * (rushFactor + 0.25 * Math.min(1F, lv.getHealth() / Math.max(1F, lv.getMaxHealth())));
                if (dungeonMiniCache.contains(en.getEntityId())) score *= 0.30;      // melt Shadow Assassins / Lost Adventurers first
                else if (starredCache.contains(en.getEntityId())) score *= 0.40;     // prioritize starred mobs to clear rooms & unlock doors
                if (isNearDungeonDanger(en.posX, en.posZ) && mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) < 0.65F) {
                    score *= 1.8; // learned mistake: deprioritize risky spots when HP isn't high
                }
            }
            if (!dungeonMode && !bossMode && miniCache.contains(en.getEntityId())) score *= 0.5; // kill tagged mini-bosses first
            if (score < bestScore) { bestScore = score; best = lv; }
        }
        return best;
    }

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent e) {
        if (e.message == null) return;
        if (e.type == 2) { // the action bar: "2123/2123 Mana"
            lastActionBar = StringUtils.stripControlCodes(e.message.getUnformattedText());
            Matcher mm = MANA_PATTERN.matcher(lastActionBar);
            if (mm.find()) {
                try {
                    mana = Integer.parseInt(mm.group(1).replace(",", ""));
                    maxMana = Integer.parseInt(mm.group(2).replace(",", ""));
                } catch (NumberFormatException ignored) { }
            }
            return;
        }
        String msg = StringUtils.stripControlCodes(e.message.getUnformattedText());
        chatLog.add(msg);
        while (chatLog.size() > 40) chatLog.removeFirst();
        if (sellGuiTicks > 0 && !sellOpened && !PLAYER_CHAT.matcher(msg).find() && msg.toLowerCase().contains("cookie")) {
            autoSell = false;   // the server refused the sell menu because there is no active Booster Cookie
            sellGuiTicks = 0;
            say("Auto sell OFF: the server says you need a Booster Cookie");
        }
        if (dungeonMode && !PLAYER_CHAT.matcher(msg).find()) {
            if (msg.contains(runEndText)) {
                runFinished = true;
            }
            String lowMsg = msg.toLowerCase();
            if (lowMsg.contains("found this map") || lowMsg.contains("dungeon starts in") || lowMsg.contains("is now ready!")) {
                if (!dungeonStarted) {
                    dungeonStarted = true;
                    if (dungeonRunStartMs == 0L) dungeonRunStartMs = System.currentTimeMillis();
                }
            }
        }
        String up = PLAYER_CHAT.matcher(msg).find() ? "" : msg.toUpperCase(); // other players' chat never changes the quest state
        boolean slayerMsg = up.contains("SLAYER") || up.contains(BOSS_NAMES[type].toUpperCase());
        if (slayerMsg && up.contains("QUEST") && up.contains("STARTED")) {   // SLAYER QUEST STARTED: Revenant Horror IV
            int t = romanTier(up);
            if (t > 0) questTier = t;
            questActive = true;
            questRequested = false;
            questAttempts = 0;
            questGuiTicks = 0;
        }
        if (slayerMsg && up.contains("QUEST") && up.contains("COMPLETE")) {
            questActive = false;    // boss killed: quest is done, take the next one (same tier)
            questRequested = false;
            lootUntilTick = tickCounter + 120;   // 6s to walk over the boss drops before they despawn
        }
        if (slayerMsg && up.contains("QUEST") && up.contains("FAILED")) {
            questActive = false;    // died to the boss: the quest failed, retake the SAME tier
            questRequested = false;
        }
        if (bossMode && (msg.startsWith("[BOSS]") || !PLAYER_CHAT.matcher(msg).find())) {
            String key = norm(msg);
            if (!key.isEmpty()) signal("CHAT:" + key);
        }
    }

    /** Queues the chosen floor again when a run ends. Returns true while it is busy waiting or joining. */
    private boolean handleDungeon() {
        if (needFreeChest) {
            if (handleFreeChestWorld()) return true;
        }
        if (dungeonDelay > 0) {
            dungeonDelay--;
            // Smart load detection: if we already loaded into the dungeon after a 3s grace period, start immediately
            if (!needJoin && !runFinished && dungeonDelay < 340 && inDungeon()) {
                dungeonDelay = 0;
            } else {
                release();
                return true;
            }
        }
        if (runFinished) {
            runFinished = false;
            needJoin = true;
            dungeonStarted = false;
            dungeonRuns++;
            long nowMs = System.currentTimeMillis();
            long elapsedMs = dungeonRunStartMs > 0L ? Math.max(1000L, nowMs - dungeonRunStartMs) : 0L;
            dungeonRunStartMs = 0L;
            String speedMsg = "";
            if (elapsedMs > 0L) {
                lastDungeonRunMs = elapsedMs;
                if (bestDungeonRunMs == 0L || elapsedMs < bestDungeonRunMs) {
                    bestDungeonRunMs = elapsedMs;
                    speedMsg = " (NEW BEST " + (elapsedMs / 1000L) + "s!)";
                } else {
                    speedMsg = " (" + (elapsedMs / 1000L) + "s, best " + (bestDungeonRunMs / 1000L) + "s)";
                }
                if (elapsedMs > 180000L && dungeonRushBonus < 3) {
                    dungeonRushBonus++;
                } else if (elapsedMs < 90000L && dungeonRushBonus > 0) {
                    dungeonRushBonus--;
                }
            }
            consecutiveDeaths = 0;
            appendDungeonHistory(false, elapsedMs);
            saveLearning();
            if (dungeonAutoFreeChest) {
                needFreeChest = true;
                freeChestTicks = 240; // up to 12 seconds to find and open the Free Chest
                freeChestPos = null;
                chestClickDelay = 20; // brief pause for reward chests to spawn
                say("Run #" + dungeonRuns + " finished" + speedMsg + "! Looking for Free Chest");
            } else {
                dungeonDelay = 300; // 15 seconds to let the score screen finish
                say("Run #" + dungeonRuns + " finished" + speedMsg + ", restarting soon");
            }
            return true;
        }
        if (!needJoin && inDungeon() && dungeonRunStartMs == 0L) {
            dungeonRunStartMs = System.currentTimeMillis();
        }
        if (needJoin || !inDungeon()) {
            needJoin = false;
            dungeonStarted = false;
            mortSearchTicks = 0;
            ignoredKeys.clear();
            activeKey = null;
            say("Joining " + FLOORS[floorIdx]);
            String cmd = joinCommand.contains("%") ? String.format(joinCommand, FLOORS[floorIdx]) : joinCommand;
            mc.thePlayer.sendChatMessage(cmd);
            dungeonDelay = 400; // wait up to 20 seconds for the dungeon to load
            return true;
        }
        // Detect dungeon room transitions (~32x32 chunk grid): reset stuck/ignored mob state when entering a new room
        int roomX = ((int) Math.floor(mc.thePlayer.posX)) >> 5;
        int roomZ = ((int) Math.floor(mc.thePlayer.posZ)) >> 5;
        if (roomX != lastDungeonRoomX || roomZ != lastDungeonRoomZ) {
            lastDungeonRoomX = roomX;
            lastDungeonRoomZ = roomZ;
            ignored = null;
            ignoreTicks = 0;
            stuckTicks = 0;
            dungeonStallTicks = 0;
        }
        // Solo / auto-start: talk to Mort in the start room to open the Ready Up menu and start the dungeon
        if (dungeonAutoStart && !dungeonStarted) {
            if (handleDungeonAutoStart()) return true;
        }
        return false; // inside a dungeon: fight whatever is nearby
    }

    /** Finds Mort in the dungeon start room, walks up, and right-clicks him to auto-start a solo run. */
    private boolean handleDungeonAutoStart() {
        if (++mortSearchTicks > 160) { // after 8s with no Mort (e.g. already started mid-run), proceed to fighting
            dungeonStarted = true;
            return false;
        }
        if (mortClickDelay > 0) mortClickDelay--;
        Entity mort = findMortNpc();
        if (mort == null) return false; // Mort not nearby -> already past start room
        double dist = mc.thePlayer.getDistanceToEntity(mort);
        if (dist > 18.0) {
            dungeonStarted = true;
            return false;
        }
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double dx = mort.posX - eyes.xCoord;
        double dy = (mort.posY + 1.2) - eyes.yCoord;
        double dz = mort.posZ - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);
        mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));
        if (dist <= 3.8) {
            release();
            if (mortClickDelay == 0) {
                mc.thePlayer.swingItem();
                mc.playerController.interactWithEntitySendPacket(mc.thePlayer, mort);
                mortClickDelay = 20;
                say("Talking to Mort to start dungeon");
            }
            return true;
        }
        boolean wantMove = flat > 1.5 && groundAhead(mc.thePlayer.rotationYaw, 1.2, 4);
        press(mc.gameSettings.keyBindForward, wantMove);
        press(mc.gameSettings.keyBindSprint, wantMove);
        if (wantMove && !mc.thePlayer.isSprinting() && !mc.thePlayer.isCollidedHorizontally) {
            mc.thePlayer.setSprinting(true);
        }
        press(mc.gameSettings.keyBindBack, false);
        press(mc.gameSettings.keyBindRight, false);
        press(mc.gameSettings.keyBindLeft, false);
        press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally);
        return true;
    }

    /** Finds the Mort NPC standing under the "Mort" nametag in the Catacombs start room. */
    private Entity findMortNpc() {
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en.isDead || (!(en instanceof EntityArmorStand) && !en.hasCustomName())) continue;
            String raw = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText()).trim().toLowerCase();
            if (!raw.equals("mort") && !raw.contains("[npc] mort")) continue;
            Entity best = null;
            double bestDist = 3.0;
            for (Entity cand : mc.theWorld.loadedEntityList) {
                if (cand == mc.thePlayer || cand instanceof EntityArmorStand || !(cand instanceof EntityLivingBase) || cand.isDead) continue;
                if (Math.abs(cand.posY - en.posY) > 3.5) continue;
                double hd = Math.hypot(cand.posX - en.posX, cand.posZ - en.posZ);
                if (hd < bestDist) { bestDist = hd; best = cand; }
            }
            if (best != null) return best;
        }
        return null;
    }



    /** Records a coordinate where the player took heavy damage during a dungeon run. */
    private void recordDungeonDangerSpot(double x, double z, double severity) {
        for (double[] spot : dungeonDangerSpots) {
            if (Math.hypot(spot[0] - x, spot[1] - z) < 5.0) {
                spot[2] = Math.min(5.0, spot[2] + severity);
                return;
            }
        }
        if (dungeonDangerSpots.size() >= 32) dungeonDangerSpots.remove(0);
        dungeonDangerSpots.add(new double[] {x, z, severity});
    }

    /** True if a position is near a spot that previously dealt heavy damage in this session. */
    private boolean isNearDungeonDanger(double x, double z) {
        for (double[] spot : dungeonDangerSpots) {
            if (spot[2] >= 0.45 && Math.hypot(spot[0] - x, spot[1] - z) < 4.5) return true;
        }
        return false;
    }

    /** Learns from a dungeon death/mistake: raises caution/healing slightly and logs the mistake spot. */
    private void recordDungeonMistake(boolean died) {
        if (died) {
            dungeonDeaths++;
            caution = Math.min(6, caution + 1);
            healBelow = Math.min(0.85F, healBelow + 0.05F);
            double hx = (tickCounter - lastDungeonHurtTick <= 60) ? lastDungeonHurtPosX : mc.thePlayer.posX;
            double hz = (tickCounter - lastDungeonHurtTick <= 60) ? lastDungeonHurtPosZ : mc.thePlayer.posZ;
            recordDungeonDangerSpot(hx, hz, 1.0);
            consecutiveDeaths++;
            appendDungeonHistory(true, 0L);
            saveLearning();
            say("Dungeon mistake #" + dungeonDeaths + ": adapting healing & avoiding risky spot");
            if (maxConsecutiveDeaths > 0 && consecutiveDeaths >= maxConsecutiveDeaths) {
                stopBot(consecutiveDeaths + " consecutive deaths in dungeon");
            }
        }
    }

    /** Logs completed dungeon runs and dungeon deaths to config/autoslayer/dungeon_history.csv. */
    private void appendDungeonHistory(boolean died, long elapsedMs) {
        try {
            File f = new File(mc.mcDataDir, "config/autoslayer/dungeon_history.csv");
            f.getParentFile().mkdirs();
            boolean fresh = !f.exists();
            FileWriter w = null;
            try {
                w = new FileWriter(f, true);
                if (fresh) w.write("time,floor,result,seconds,best_seconds,rush_bonus,danger_spots\n");
                w.write(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date()) + ","
                        + FLOORS[floorIdx] + "," + (died ? "died" : "cleared") + "," + (elapsedMs / 1000L) + ","
                        + (bestDungeonRunMs / 1000L) + "," + dungeonRushBonus + "," + dungeonDangerSpots.size() + "\n");
            } finally {
                if (w != null) try { w.close(); } catch (Exception ignored2) { }
            }
        } catch (Exception ignored) { }
    }

    /** Detects Catacombs floor bosses (Bonzo, Scarf, Professor, Livid, Sadan, Necron, etc.) by overhead nametag. */
    private EntityLivingBase scanForDungeonBoss() {
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            String raw = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (PET_TAG.matcher(raw).find()) continue;
            String low = raw.toLowerCase();
            if (!isDungeonBossName(low)) continue;
            // Require a health/level marker so dialogue or item labels don't falsely trigger boss mode
            if (!raw.contains("\u2764") && !HP_PATTERN.matcher(raw).find() && !low.contains("[lv")) continue;
            EntityLivingBase boss = resolveDungeonMob(en);
            if (boss != null) return boss;
        }
        return null;
    }

    private static boolean isDungeonBossName(String low) {
        for (String b : DUNGEON_BOSSES) {
            if (low.contains(b)) return true;
        }
        return false;
    }

    private static boolean isDungeonMiniName(String low) {
        for (String m : DUNGEON_MINIS) {
            if (low.contains(m)) return true;
        }
        return false;
    }

    /** True if an EntityPlayer is a server-spawned dungeon NPC (UUID v2) and NOT a real teammate (UUID v4). */
    private static boolean isDungeonNpcPlayer(EntityPlayer p) {
        return p.getUniqueID() != null && p.getUniqueID().version() != 4;
    }

    /** Resolves a dungeon mob or player-model NPC (Shadow Assassin, Livid, Lost Adventurer) standing under a nametag. */
    private EntityLivingBase resolveDungeonMob(Entity tag) {
        EntityLivingBase best = null;
        double bestDist = 3.5;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en == mc.thePlayer || en instanceof EntityArmorStand || !(en instanceof EntityLivingBase) || en.isDead) continue;
            if (((EntityLivingBase) en).getHealth() <= 0) continue;
            if (en instanceof EntityPlayer) {
                if (!isDungeonNpcPlayer((EntityPlayer) en)) continue; // never target real teammates
            } else if (!(en instanceof EntityMob)) {
                continue;
            }
            if (Math.abs(en.posY - tag.posY) > 3.5) continue;
            double hd = Math.hypot(en.posX - tag.posX, en.posZ - tag.posZ);
            if (hd < bestDist) { bestDist = hd; best = (EntityLivingBase) en; }
        }
        return best;
    }

    /** Finds a dropped Wither Key or Blood Key entity nearby so the bot can run over and pick it up. */
    private Entity findDungeonKey() {
        if (activeKey != null) {
            if (activeKey.isDead || activeKey.worldObj != mc.theWorld) {
                activeKey = null;
                keyTicks = 0;
                keyStuckTicks = 0;
            } else if (keyTicks > 80) { // unreachable key (e.g. behind locked door): skip it
                ignoredKeys.add(activeKey.getEntityId());
                activeKey = null;
                keyTicks = 0;
                keyStuckTicks = 0;
            } else {
                return activeKey;
            }
        }
        Entity best = null;
        double bestDist = 24.0;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en.isDead || ignoredKeys.contains(en.getEntityId())) continue;
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            String low = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText()).toLowerCase();
            if (!low.contains("wither key") && !low.contains("blood key")) continue;
            if (Math.abs(en.posY - mc.thePlayer.posY) > 6.0) continue;
            double d = mc.thePlayer.getDistanceToEntity(en);
            if (d < bestDist) { bestDist = d; best = en; }
        }
        if (best != null) {
            activeKey = best;
            keyTicks = 0;
            keyStuckTicks = 0;
            aotvAimed = false;
            say("Dungeon key detected! Going to pick it up");
        }
        return activeKey;
    }

    /** Sprints/teleports to a dungeon key entity to pick it up, with obstacle sidestepping. */
    private void goToEntity(Entity target) {
        keyTicks++;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double dx = target.posX - eyes.xCoord;
        double dy = (target.posY + 0.5) - eyes.yCoord;
        double dz = target.posZ - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));
        boolean needMove = flat > 0.5 || Math.abs(target.posY - mc.thePlayer.posY) > 1.0;
        boolean wantMove = needMove && groundAhead(mc.thePlayer.rotationYaw, 1.2, 4);
        press(mc.gameSettings.keyBindForward, wantMove);
        press(mc.gameSettings.keyBindSprint, wantMove);
        if (wantMove && !mc.thePlayer.isSprinting() && !mc.thePlayer.isCollidedHorizontally) {
            mc.thePlayer.setSprinting(true);
        }
        press(mc.gameSettings.keyBindBack, false);
        press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally || (target.posY - mc.thePlayer.posY > 0.5 && flat < 4.0));

        double moved = Math.abs(mc.thePlayer.posX - lastX) + Math.abs(mc.thePlayer.posZ - lastZ);
        lastX = mc.thePlayer.posX;
        lastZ = mc.thePlayer.posZ;
        keyStuckTicks = (needMove && moved < 0.03) ? keyStuckTicks + 1 : 0;
        if (keyStuckTicks > 12) {
            if (keyStuckTicks % 16 == 0) strafeRight = !strafeRight;
            press(mc.gameSettings.keyBindRight, strafeRight);
            press(mc.gameSettings.keyBindLeft, !strafeRight);
            press(mc.gameSettings.keyBindJump, true);
        } else {
            press(mc.gameSettings.keyBindRight, false);
            press(mc.gameSettings.keyBindLeft, false);
        }

        if (aotvDelay == 0 && dist > aotvDistance && findSlot(aotvItem) >= 0
                && groundAhead(mc.thePlayer.rotationYaw, Math.min(11.0, flat), 10)) {
            if (aotvAimed) {
                useItem(aotvItem);
                aotvAimed = false;
                aotvDelay = aotvCooldown;
                keyStuckTicks = 0;
            } else {
                aotvAimed = true;
            }
        } else {
            aotvAimed = false;
        }
    }

    /** Auto-clicks the Ready Up button in Mort's dungeon start menu. */
    private boolean handleDungeonReadyGui() {
        Container c = ((GuiChest) mc.currentScreen).inventorySlots;
        Slot ready = null;
        for (Slot sl : c.inventorySlots) {
            if (sl.inventory == mc.thePlayer.inventory || !sl.getHasStack()) continue;
            String n = StringUtils.stripControlCodes(sl.getStack().getDisplayName()).toLowerCase();
            if ((n.contains("ready up") || n.contains("click to ready") || n.contains("start dungeon"))
                    && !n.contains("unready") && !n.contains("already")) {
                ready = sl;
                break;
            }
        }
        if (ready == null) return false;
        release();
        if (dungeonReadyDelay > 0) { dungeonReadyDelay--; return true; }
        mc.playerController.windowClick(c.windowId, ready.slotNumber, 0, 0, mc.thePlayer);
        dungeonReadyDelay = 30;
        dungeonStarted = true;
        say("Auto-readied & started dungeon");
        return true;
    }


    /** Walks to and right-clicks the Free (Wood) Dungeon Reward Chest after a run ends. */
    private boolean handleFreeChestWorld() {
        if (--freeChestTicks <= 0) {
            needFreeChest = false;
            freeChestPos = null;
            dungeonDelay = 80;
            say("Free Chest not found in time, restarting run");
            return true;
        }
        if (chestClickDelay > 0) chestClickDelay--;
        if (freeChestPos == null || !isChestBlock(freeChestPos)) {
            freeChestPos = findFreeChest();
        }
        if (freeChestPos == null) {
            release();
            return true; // wait for reward chests to spawn
        }
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double tx = freeChestPos.getX() + 0.5;
        double ty = freeChestPos.getY() + 0.5;
        double tz = freeChestPos.getZ() + 0.5;
        double dx = tx - eyes.xCoord;
        double dy = ty - eyes.yCoord;
        double dz = tz - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));

        if (dist <= 4.0) {
            release();
            if (chestClickDelay == 0) {
                mc.thePlayer.swingItem();
                mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld, mc.thePlayer.getHeldItem(),
                        freeChestPos, EnumFacing.UP, new Vec3(tx, ty, tz));
                chestClickDelay = 15;
            }
            return true;
        }
        boolean wantMove = flat > 1.5 && groundAhead(mc.thePlayer.rotationYaw, 1.2, 4);
        press(mc.gameSettings.keyBindForward, wantMove);
        press(mc.gameSettings.keyBindSprint, wantMove);
        if (wantMove && !mc.thePlayer.isSprinting() && !mc.thePlayer.isCollidedHorizontally) {
            mc.thePlayer.setSprinting(true);
        }
        press(mc.gameSettings.keyBindBack, false);
        press(mc.gameSettings.keyBindRight, false);
        press(mc.gameSettings.keyBindLeft, false);
        press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally || (freeChestPos.getY() - mc.thePlayer.posY > 0.5 && flat < 4.0));
        if (aotvDelay == 0 && dist > aotvDistance && findSlot(aotvItem) >= 0
                && groundAhead(mc.thePlayer.rotationYaw, Math.min(11.0, flat), 10)) {
            if (aotvAimed) {
                useItem(aotvItem);
                aotvAimed = false;
                aotvDelay = aotvCooldown;
            } else {
                aotvAimed = true;
            }
        } else {
            aotvAimed = false;
        }
        return true;
    }

    private boolean isChestBlock(BlockPos pos) {
        if (pos == null || mc.theWorld == null) return false;
        return mc.theWorld.getBlockState(pos).getBlock() == Blocks.chest
                || mc.theWorld.getBlockState(pos).getBlock() == Blocks.trapped_chest;
    }

    /** Finds the Free (Wood) Reward Chest by its overhead hologram ("Wood Chest" / "FREE"). */
    private BlockPos findFreeChest() {
        BlockPos best = null;
        double bestDist = 28.0;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en.isDead || (!(en instanceof EntityArmorStand) && !en.hasCustomName())) continue;
            String low = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText()).toLowerCase();
            boolean isFreeLabel = low.contains("wood chest") || low.equals("free") || low.contains("free chest");
            if (!isFreeLabel) continue;
            if (low.contains("bedrock") || low.contains("obsidian") || low.contains("emerald") || low.contains("diamond") || low.contains("gold")) continue;
            int ex = (int) Math.floor(en.posX);
            int ey = (int) Math.floor(en.posY);
            int ez = (int) Math.floor(en.posZ);
            for (int x = ex - 2; x <= ex + 2; x++) {
                for (int y = ey - 3; y <= ey + 1; y++) {
                    for (int z = ez - 2; z <= ez + 2; z++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (!isChestBlock(p)) continue;
                        double d = mc.thePlayer.getDistance(x + 0.5, y + 0.5, z + 0.5);
                        if (d < bestDist) { bestDist = d; best = p; }
                    }
                }
            }
        }
        return best;
    }

    /** Clicks the "Open Reward Chest" button inside the Free Chest GUI. */
    private boolean handleFreeChestGui() {
        Container c = ((GuiChest) mc.currentScreen).inventorySlots;
        Slot openBtn = null;
        for (Slot sl : c.inventorySlots) {
            if (sl.inventory == mc.thePlayer.inventory || !sl.getHasStack()) continue;
            String n = StringUtils.stripControlCodes(sl.getStack().getDisplayName()).toLowerCase();
            if (n.contains("open reward chest") || n.contains("claim reward") || n.contains("open chest")) {
                openBtn = sl;
                break;
            }
        }
        if (openBtn == null) return false;
        release();
        if (chestClickDelay > 0) { chestClickDelay--; return true; }
        mc.playerController.windowClick(c.windowId, openBtn.slotNumber, 0, 0, mc.thePlayer);
        needFreeChest = false;
        freeChestPos = null;
        dungeonDelay = 100; // 5 seconds after opening chest before queuing next run
        closeGuiDelay = 25; // the loot screen stays open until closed: close it so the bot can go on
        say("Opened Free Chest! Restarting run soon");
        return true;
    }

    private void closeChestGui() {
        guiOpenTicks = 0;
        closeGuiDelay = 0;
        if (mc.thePlayer != null) mc.thePlayer.closeScreen();
        mc.displayGuiScreen(null);
    }

    private boolean inDungeon() {
        if (tickCounter >= dungeonCheckAt) {
            inDungeonCache = scanDungeon();
            dungeonCheckAt = tickCounter + 20;
        }
        return inDungeonCache;
    }

    private boolean scanDungeon() {
        if (mc.theWorld == null) return false;
        Scoreboard sb = mc.theWorld.getScoreboard();
        if (sb == null) return false;
        ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
        if (obj == null) return false;
        Collection<Score> scores = sb.getSortedScores(obj);
        for (Score sc : scores) {
            ScorePlayerTeam team = sb.getPlayersTeam(sc.getPlayerName());
            String line = StringUtils.stripControlCodes(ScorePlayerTeam.formatPlayerName(team, sc.getPlayerName()));
            if (line.contains(dungeonText)) return true;
        }
        return false;
    }

    @SubscribeEvent
    public void onRender(RenderGameOverlayEvent.Post e) {
        if (e.type != RenderGameOverlayEvent.ElementType.TEXT || !enabled || !showHud || mc.thePlayer == null) return;
        if (mc.currentScreen != null) return; // don't draw the HUD over open menus
        float frac = mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth());
        String state = frac < lowLine() ? "Low HP, waiting"
                : sellGuiTicks > 0 ? "Selling items"
                : needFreeChest ? "Opening free chest"
                : dungeonDelay > 0 ? "Joining / waiting"
                : (dungeonMode && dungeonAutoStart && !dungeonStarted) ? "Starting dungeon"
                : activeBeacon != null ? "Picking beacon"
                : activeKey != null ? "Picking key"
                : escapeTicks > 0 ? "Dodging" : counterTicks > 0 ? "Counter-attack"
                : bossMode ? "Boss fight" : "Farming";
        String what = dungeonMode ? "Dungeon " + FLOORS[floorIdx] : NAMES[type];
        mc.fontRendererObj.drawStringWithShadow("AutoSlayer ON: " + what + " | " + state, HUD_X, HUD_Y, 0x55FF55);
        String healStatus = healDelay == 0 ? "READY" : ((healDelay + 19) / 20) + "s";
        mc.fontRendererObj.drawStringWithShadow("Heal: " + healStatus + " (at " + Math.round(healBelow * 100)
                + "%) | hit every " + ATTACK_DELAYS[delayIdx] + " ticks", HUD_X, HUD_Y + 10, healDelay == 0 ? 0x55FF55 : 0xFFFF55);
        if (bossMode) {
            StringBuilder learned = new StringBuilder();
            for (int b = 1; b <= 19; b++) if (hitCounts[b] >= LEARN_MIN_HITS) learned.append(b * 5).append("% ");
            String dodgeEta = (nextDodgeTick > tickCounter) ? " | dodge in " + ((nextDodgeTick - tickCounter + 19) / 20) + "s" : "";
            mc.fontRendererObj.drawStringWithShadow("Boss HP " + Math.round(lastBossFrac * 100) + "%"
                    + (learned.length() > 0 ? " | dodges at " + learned : "")
                    + " | hit " + Math.round(bigHitSize * 100) + "% | signs " + knownSigns() + dodgeEta,
                    HUD_X, HUD_Y + 30, 0xFF5555);
            String threatLabel = currentThreat >= 0.85 ? "CRITICAL" : currentThreat >= 0.60 ? "HIGH" : currentThreat >= 0.30 ? "MEDIUM" : "LOW";
            int threatColor = currentThreat >= 0.85 ? 0xFF5555 : currentThreat >= 0.60 ? 0xFFAA00 : currentThreat >= 0.30 ? 0xFFFF55 : 0x55FF55;
            String plan = memoryReady() && goalCell >= 0 ? "stand " + zoneName(goalCell) : "scouting safe spots";
            mc.fontRendererObj.drawStringWithShadow("Plan: " + plan + " | boss " + STATES[bState]
                + (predictedState >= 0 ? " -> " + STATES[predictedState] : "")
                + " | Threat: " + threatLabel + bossEta(), HUD_X, HUD_Y + 40, threatColor);
        }
        mc.fontRendererObj.drawStringWithShadow((dungeonMode ? "Runs " + dungeonRuns + (bestDungeonRunMs > 0L ? " (best " + (bestDungeonRunMs / 1000L) + "s)" : "") + " | " : "") + "Bosses " + bossKills + " | Deaths " + deaths + sessionText(), HUD_X, HUD_Y + 20, 0xFFFFFF);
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
        if (died) postMortem();
        if (!died && ticks < 100) return; // too short to learn from

        if (died) { deaths++; consecutiveDeaths++; } else { bossKills++; consecutiveDeaths = 0; }
        totalFightTicks += ticks;
        if (!died) {
            sessionKills++;
            sessionFightTicks += ticks;
            winStreak++;
            if (minFrac > 0.5F && winStreak >= 2 && caution > 0) { caution--; winStreak = 0; } // easy wins: relax again
        }
        appendHistory(died, ticks);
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
        sendWebhook(died ? "**Death** - " + profileKey + " (caution " + caution + ")"
                : "**Boss killed** - " + profileKey + " in " + ticks / 20 + "s");
        checkStop();
    }

    // ---- Memory: one profile per boss type / dungeon floor, saved in .minecraft/config/autoslayer/ ----

    private String currentKey() {
        if (dungeonMode) return FLOORS[floorIdx] + "-stable-v3";
        if (minibossMode) return "miniboss-" + NAMES[type] + "-stable-v3";
        // Separate tiers: a dangerous T4 Voidgloom HP phase must not affect T3.
        return NAMES[type] + "-T" + questTier + "-stable-v3";
    }

    private File profileFile(String key) {
        return new File(mc.mcDataDir, "config/autoslayer/" + key + ".properties");
    }

    private File legacyFile() {
        return new File(mc.mcDataDir, "config/autoslayer.properties"); // the old single shared memory file
    }

    /** Switches to the memory of the boss you are farming now (saving the old one first). */
    private void ensureProfile() {
        String key = currentKey();
        if (key.equals(profileKey)) return;
        if (!profileKey.isEmpty()) saveLearning();
        profileKey = key;
        resetLearning();
        loadLearning();
        say("Memory for " + key + ": " + bossKills + " kills, " + deaths + " deaths");
    }

    private void resetLearning() {
        healBelow = HEAL_BELOW;
        delayIdx = 0;
        bigHitSize = 0;
        Arrays.fill(fightTime, 0L);
        Arrays.fill(hitCounts, 0);
        Arrays.fill(intervalCounts, 0);
        Arrays.fill(cellDmg, 0);
        Arrays.fill(cellTime, 0);
        Arrays.fill(stateDmg, 0);
        Arrays.fill(stateTicks, 0);
        Arrays.fill(trans, 0);
        Arrays.fill(seqTrans, 0);
        predictedState = -1;
        lastSequencePrediction = -1000;
        sig.clear();
        recentSig.clear();
        bossKills = 0;
        deaths = 0;
        totalFightTicks = 0;
        caution = 0;
        winStreak = 0;
        tankExtra = 0F;
        escapeExtra = 0;
        kiteNoHeal = false;
        Arrays.fill(phaseCare, 0);
        Arrays.fill(cellPenalty, 0);
        deathLog.clear();
        learnedBurstHp = -1;
        lastObservedBossHp = -1;
        learnedBurstTriggered = false;
        tagFrac = -1;
        tagHp = -1;
        tagMaxHp = -1;
        nextDodgeTick = 0;
        goalCell = -1;
        dodgeLeadTicks = 0;
        cleanDodgeStreak = 0;
        bestDungeonRunMs = 0L;
        dungeonRushBonus = 0;
        dungeonRuns = 0;
        dungeonDeaths = 0;
        dungeonDangerSpots.clear();
    }

    private static String joinD(double[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) sb.append(i > 0 ? "," : "").append(a[i]);
        return sb.toString();
    }

    private static String joinI(int[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) sb.append(i > 0 ? "," : "").append(a[i]);
        return sb.toString();
    }

    private static void parseD(String s, double[] a) {
        if (s.isEmpty()) return;
        String[] p = s.split(",");
        for (int i = 0; i < a.length && i < p.length; i++) { try { a[i] = Double.parseDouble(p[i].trim()); } catch (NumberFormatException ignored) { } }
    }

    private static void parseI(String s, int[] a) {
        if (s.isEmpty()) return;
        String[] p = s.split(",");
        for (int i = 0; i < a.length && i < p.length; i++) { try { a[i] = Integer.parseInt(p[i].trim()); } catch (NumberFormatException ignored) { } }
    }

    private void saveLearning() {
        if (profileKey.isEmpty()) return;
        try {
            Properties pr = new Properties();
            pr.setProperty("healBelow", String.valueOf(healBelow));
            pr.setProperty("delayIdx", String.valueOf(delayIdx));
            for (int i = 0; i < fightTime.length; i++) pr.setProperty("time" + i, String.valueOf(fightTime[i]));
            pr.setProperty("hits", joinI(hitCounts));
            pr.setProperty("iv", joinI(intervalCounts));
            pr.setProperty("bigHit", String.valueOf(bigHitSize));
            pr.setProperty("learnedBurstHp", String.valueOf(learnedBurstHp));
            pr.setProperty("cellDmg", joinD(cellDmg));
            pr.setProperty("cellTime", joinD(cellTime));
            pr.setProperty("stateDmg", joinD(stateDmg));
            pr.setProperty("stateTicks", joinD(stateTicks));
            pr.setProperty("trans", joinI(trans));
            pr.setProperty("seqTrans", joinI(seqTrans));
            pr.setProperty("kills", String.valueOf(bossKills));
            pr.setProperty("deaths", String.valueOf(deaths));
            pr.setProperty("fightTicks", String.valueOf(totalFightTicks));
            pr.setProperty("caution", String.valueOf(caution));
            pr.setProperty("winStreak", String.valueOf(winStreak));
            pr.setProperty("tankExtra", String.valueOf(tankExtra));
            pr.setProperty("escapeExtra", String.valueOf(escapeExtra));
            pr.setProperty("dodgeLeadTicks", String.valueOf(dodgeLeadTicks));
            pr.setProperty("kiteNoHeal", String.valueOf(kiteNoHeal));
            pr.setProperty("phaseCare", joinD(phaseCare));
            pr.setProperty("cellPenalty", joinD(cellPenalty));
            StringBuilder dl = new StringBuilder();
            for (String d : deathLog) dl.append(dl.length() > 0 ? ";" : "").append(d);
            pr.setProperty("deathLog", dl.toString());
            pr.setProperty("bestDungeonRunMs", String.valueOf(bestDungeonRunMs));
            pr.setProperty("dungeonRushBonus", String.valueOf(dungeonRushBonus));
            pr.setProperty("dungeonRuns", String.valueOf(dungeonRuns));
            pr.setProperty("dungeonDeaths", String.valueOf(dungeonDeaths));
            StringBuilder ds = new StringBuilder();
            for (double[] sp : dungeonDangerSpots) {
                if (ds.length() > 0) ds.append(";");
                ds.append(Math.round(sp[0] * 10.0) / 10.0).append(",").append(Math.round(sp[1] * 10.0) / 10.0).append(",").append(Math.round(sp[2] * 100.0) / 100.0);
            }
            pr.setProperty("dungeonDangerSpots", ds.toString());
            int n = 0;
            for (Map.Entry<String, int[]> en : sig.entrySet()) {
                if (en.getValue()[1] > 0 && n < 200) {
                    pr.setProperty("sig" + n, en.getKey().replace("|", "/") + "|" + en.getValue()[0] + "|" + en.getValue()[1]);
                    n++;
                }
            }
            pr.setProperty("sigCount", String.valueOf(n));
            File f = profileFile(profileKey);
            f.getParentFile().mkdirs();
            File tmp = new File(f.getPath() + ".tmp"); // write aside first so a crash cannot ruin the memory
            FileOutputStream out = null;
            try {
                out = new FileOutputStream(tmp);
                pr.store(out, "AutoSlayer memory: " + profileKey);
            } finally {
                if (out != null) try { out.close(); } catch (Exception ignored2) { }
            }
            if (f.exists()) f.delete();
            tmp.renameTo(f);
        } catch (Exception ignored) { }
    }

    private void loadLearning() {
        try {
            File f = profileFile(profileKey);
            boolean legacy = false;
            if (!f.exists()) {
                f = legacyFile();       // first run after the update: take over what the old version learned
                if (!f.exists()) return;
                legacy = true;
            }
            Properties pr = new Properties();
            FileInputStream in = null;
            try {
                in = new FileInputStream(f);
                pr.load(in);
            } finally {
                if (in != null) try { in.close(); } catch (Exception ignored2) { }
            }
            healBelow = Float.parseFloat(pr.getProperty("healBelow", String.valueOf(healBelow)));
            delayIdx = Math.max(0, Math.min(ATTACK_DELAYS.length - 1, Integer.parseInt(pr.getProperty("delayIdx", String.valueOf(delayIdx)))));
            for (int i = 0; i < fightTime.length; i++) fightTime[i] = Long.parseLong(pr.getProperty("time" + i, "0"));
            parseI(pr.getProperty("hits", ""), hitCounts);
            parseI(pr.getProperty("iv", ""), intervalCounts);
            bigHitSize = Float.parseFloat(pr.getProperty("bigHit", "0"));
            learnedBurstHp = Double.parseDouble(pr.getProperty("learnedBurstHp", "-1"));
            parseD(pr.getProperty("cellDmg", ""), cellDmg);
            parseD(pr.getProperty("cellTime", ""), cellTime);
            parseD(pr.getProperty("stateDmg", ""), stateDmg);
            parseD(pr.getProperty("stateTicks", ""), stateTicks);
            parseI(pr.getProperty("trans", ""), trans);
            parseI(pr.getProperty("seqTrans", ""), seqTrans);
            bossKills = Integer.parseInt(pr.getProperty("kills", "0"));
            deaths = Integer.parseInt(pr.getProperty("deaths", "0"));
            totalFightTicks = Long.parseLong(pr.getProperty("fightTicks", "0"));
            caution = Integer.parseInt(pr.getProperty("caution", "0"));
            winStreak = Integer.parseInt(pr.getProperty("winStreak", "0"));
            tankExtra = Float.parseFloat(pr.getProperty("tankExtra", "0"));
            escapeExtra = Integer.parseInt(pr.getProperty("escapeExtra", "0"));
            dodgeLeadTicks = Integer.parseInt(pr.getProperty("dodgeLeadTicks", "0"));
            kiteNoHeal = Boolean.parseBoolean(pr.getProperty("kiteNoHeal", "false"));
            parseD(pr.getProperty("phaseCare", ""), phaseCare);
            parseD(pr.getProperty("cellPenalty", ""), cellPenalty);
            String dls = pr.getProperty("deathLog", "");
            if (!dls.isEmpty()) deathLog.addAll(Arrays.asList(dls.split(";")));
            bestDungeonRunMs = Long.parseLong(pr.getProperty("bestDungeonRunMs", "0"));
            dungeonRushBonus = Integer.parseInt(pr.getProperty("dungeonRushBonus", "0"));
            dungeonRuns = Integer.parseInt(pr.getProperty("dungeonRuns", "0"));
            dungeonDeaths = Integer.parseInt(pr.getProperty("dungeonDeaths", "0"));
            String dss = pr.getProperty("dungeonDangerSpots", "");
            if (!dss.isEmpty()) {
                for (String item : dss.split(";")) {
                    String[] p = item.split(",");
                    if (p.length >= 3) {
                        try {
                            dungeonDangerSpots.add(new double[] {Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])});
                        } catch (NumberFormatException ignored2) { }
                    }
                }
            }
            int n = Integer.parseInt(pr.getProperty("sigCount", "0"));
            for (int i = 0; i < n; i++) {
                String[] parts = pr.getProperty("sig" + i, "").split("\\|");
                if (parts.length >= 3) sig.put(parts[0], new int[] {Integer.parseInt(parts[1]), Integer.parseInt(parts[2])});
            }
            if (legacy) {
                f.renameTo(new File(f.getParentFile(), "autoslayer.properties.imported"));
                saveLearning();
            }
        } catch (Exception ignored) { }
    }

    /** One line per finished boss fight, so nothing is forgotten (open history.csv in Excel). */
    private void appendHistory(boolean died, long ticks) {
        try {
            File f = new File(mc.mcDataDir, "config/autoslayer/history.csv");
            f.getParentFile().mkdirs();
            boolean fresh = !f.exists();
            FileWriter w = null;
            try {
                w = new FileWriter(f, true);
                if (fresh) w.write("time,profile,result,seconds,lowest_hp_pct,heal_at_pct,hit_every_ticks,biggest_hit_pct,known_signs,hit_interval_s\n");
                w.write(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date()) + "," + profileKey + ","
                        + (died ? "died" : "won") + "," + ticks / 20 + "," + Math.round(minFrac * 100) + "," + Math.round(healBelow * 100) + ","
                        + ATTACK_DELAYS[delayIdx] + "," + Math.round(bigHitSize * 100) + "," + knownSigns() + "," + bestInterval() + "\n");
            } finally {
                if (w != null) try { w.close(); } catch (Exception ignored2) { }
            }
        } catch (Exception ignored) { }
    }

    /** Remembers any beacons already in the area before the boss spawns so we only chase thrown boss beacons. */
    private void snapshotExistingBeacons() {
        ignoredBeacons.clear();
        beaconScanTick = -1;
        if (mc.theWorld == null || mc.thePlayer == null) return;
        for (TileEntity te : mc.theWorld.loadedTileEntityList) {
            if (te instanceof TileEntityBeacon && te.getPos() != null) {
                ignoredBeacons.add(te.getPos());
            }
        }
        int px = (int) Math.floor(mc.thePlayer.posX);
        int py = (int) Math.floor(mc.thePlayer.posY);
        int pz = (int) Math.floor(mc.thePlayer.posZ);
        for (int x = px - 22; x <= px + 22; x++) {
            for (int y = py - 6; y <= py + 6; y++) {
                for (int z = pz - 22; z <= pz + 22; z++) {
                    BlockPos p = new BlockPos(x, y, z);
           
