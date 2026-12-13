package com.example.autoslayer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.item.EntityFallingBlock;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntityBlaze;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.monster.EntityGuardian;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.monster.EntitySpider;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.event.ClickEvent;
import net.minecraft.block.Block;
import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockWall;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityBeacon;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSkull;
import net.minecraft.item.ItemSword;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.StringUtils;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraftforge.client.ClientCommandHandler;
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

@Mod(modid = "autoslayer", name = "AutoSlayer", version = "3.10.2", clientSideOnly = true)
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
    private String questCommand = "use:Maddox Batphone";
    private int questTier = 4;                      // last known quest tier (read from the quest/boss name, e.g. "... IV")
    private boolean questActive = true;             // we believe a slayer quest is currently running
    private boolean questRequested;                 // command sent, waiting for the server to confirm
    private EntityLivingBase lastTarget;                // to count normal mob kills for the speed readout
    private int mobKills;
    private int mana = -1, maxMana = -1;                // read from the action bar
    private boolean debugItems = false;                  // say "Used <item>" in chat so you can check the timing
    private int questGuiTicks, questClickDelay;         // while > 0 the bot may click through the slayer menu
    private int questAttempts;                       // commands sent without a confirmation
    private long questRetryAt;                      // resend the command if no confirmation by then
    // v3.9: Maddox Batphone [OPEN MENU] click, server-side death tracking, End Spawn stabilisation
    private String pendingBatphoneCmd = null;
    private int pendingBatphoneDelay = 0;
    private long lastBatphoneClickTick = -1000;
    private long lastDeathHandledTick = -1000;
    private long lastNearBossTick = -1000;
    private int postDeathCooldownTicks = 0;
    private double prevTickX = Double.NaN, prevTickY = Double.NaN, prevTickZ = Double.NaN;
    private float prevTickHpFrac = 1.0F;
    private boolean pendingServerDeath = false;
    private String pendingDeathReason = "";
    private boolean laserGuardianNear = false;       // cached: live Broken Heart Radiation Guardian beam near the boss
    private long laserGuardianScanTick = -1000;
    private double aotvDistance = 9.0;             // teleport when the target is farther than this
    private int aotvCooldown = 10;                  // ticks between teleports (20 = 1 second)
    private String iceWand = "Ice Spray Wand";      // part of your ice wand's name
    private String healPotion = "Healing";          // part of your backup healing potion's name
    private int healDelayTicks = 140;               // ticks the heal is considered active (140 = 7s)
    private int potionDelay;                        // ticks between backup-potion uses
    private int pendingRestoreSlot = -1;            // hotbar slot to restore after a utility item was used
    private int pendingRestoreTicks;
    private int idleTicks;                          // ticks spent with no target (anti-AFK drift)
    private int attackCount;                        // total boss attacks this session (jitter, blocking, W-tap)
    private int sprintResetTicks;                   // >0: W-tap, sprint dropped briefly
    private long lootUntilTick;                     // collect ground drops until this tick
    private int stopAfterKills, stopAfterDeaths, stopAfterMinutes;  // session limits, 0 = no limit
    private String webhookUrl = "";                 // Discord webhook for kills/deaths/stops, empty = off
    private boolean deathScreenshot = false;        // screenshot on death (default OFF since v3.10.1: it can freeze phones for seconds)
    private String weaponItem = "";                 // optional custom weapon name part (for non-sword/non-axe weapons)
    private String ignoreLoot = "rotten flesh,bone,string,spider eye,cobblestone,arrow,ender pearl";
    private int maxConsecutiveDeaths = 3;           // auto-pause if you die this many times in a row (0 = off)
    private int consecutiveDeaths;
    private long lastNoHealAlertTick = -10000;
    private int beaconClickDelay;
    // v23: item cooldown learning, safety pause, dump key
    private String lastUsedItem = "";
    private long lastUsedTick = -1000;
    private boolean safetyPauseOnChat = true;
    private String lastActionBar = "";
    private final java.util.LinkedList<String> chatLog = new java.util.LinkedList<String>();
    private final KeyBinding dumpKey = new KeyBinding("Dump game text to file", Keyboard.KEY_G, "Auto Slayer");
    private static final Pattern COOLDOWN_PATTERN = Pattern.compile("cooldown[^0-9]*([0-9]+)\\s*(?:more\\s+)?s", Pattern.CASE_INSENSITIVE);
    // v2.4: auto sell, scoreboard quest sync, T4 hits-phase, session/state tracking
    private boolean autoSell = false;
    private String sellCommand = "/trades";
    private int sellFreeSlots = 1;
    private String sellProtect = "booster cookie,skyblock menu,pet,wither key,blood key,dungeon key";
    private int sellGuiTicks, sellClickDelay, sellCount, sellFails, sellTotal, lastSellSlot = -1;
    private boolean sellOpened;
    private long sellRetryAt;
    private final Map<Integer, Integer> sellTries = new HashMap<Integer, Integer>();
    private String[] sellProtectParts = new String[0];
    private String sellProtectSource = null;
    private boolean syncTypeFromScoreboard = true;
    private boolean questSeenOnBoard;
    private boolean bossSpawnedOnBoard;
    private int strayGuiTicks;
    private int sessionDeaths;
    private EntityLivingBase lastSeenBoss;
    private boolean questCompleteSeen;
    private Object joinWorld;
    private long lastTankSay;
    private EntityLivingBase tagBossRef;
    private boolean voidgloomHitsPhase;
    private int bossWaitTicks;                      // ticks the quest board says the boss is up but no boss mob is resolved yet
    private int questBoardMisses;                   // consecutive scoreboard reads without a slayer quest line
    private float aimYaw;                           // yaw straight at the current travel/fight target (before wall steering)
    private Pattern namePattern;                    // cached "my name as a word" chat pattern
    private String namePatternFor;
    // v3.6: pause key, LOS cache, webhook alert rate-limits, hotbar watch
    private final KeyBinding pauseKey = new KeyBinding("Pause auto slayer", Keyboard.KEY_END, "Auto Slayer");
    private boolean paused;
    private final Map<Integer, Long> losCache = new HashMap<Integer, Long>();
    private int consecutiveHealFails;
    private long lowManaSinceTick = -1;
    private long lastManaAlertTick = -10000;
    private long lastHealFailAlertTick = -10000;
    private long lastBossLostAlertTick = -10000;
    private final boolean[] hotbarSeen = new boolean[6];
    private final boolean[] hotbarWarned = new boolean[6];
    // v2.5: laser phase state, mana-aware healing, throttled beacon scans
    private long laserUntilTick = -1;               // laser phase is active until this tick (beacons skipped, retreat kept)
    private int laser66Ticks = 165;                 // how long Broken Heart Radiation lasts at 83% and 50% (165 = 8.25s)
    private int laser33Ticks = 165;                 // how long it lasts at 17% (165 = 8.25s)
    private long healNoManaUntil = -1;              // heal item failed for mana: use the backup potion until then
    private int healFailMana = -1;                  // the mana we had when the heal item last failed
    private long healFailTick = -10000;
    private long manaSeenTick = -10000;             // last tick the action bar gave us a mana value
    private long beaconIdleScanTick = -10000;       // throttle for beacon scans while no boss fight is running
    private long lastBeaconSayTick = -10000;        // keeps beacon chat lines from spamming
    private boolean lookAtHeads = true;             // glance at T3/T4 Voidgloom Nukekubi floating heads
    private Entity activeHead;
    private int headLookTicks;
    // Timed retry map replaces a permanent ignore list: an unbroken head is tried again after 2 seconds
    private final Map<Integer, Long> headRetryAfter = new HashMap<Integer, Long>();
    private int swordCooldown = 82;                 // Atomsplit Katana Soulcry has a 4s cooldown (learned from chat too)
    private static final Pattern HITS_PATTERN = Pattern.compile("\\bhits?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ROMAN_PATTERN = Pattern.compile("\\b(IV|V|III|II|I)\\b");
    private static final Pattern NORM_PATTERN = Pattern.compile("[0-9.,/%:|]");
    // v2.9: smart wall detection, line-of-sight filtering, persistent corner steering
    private boolean skipWalledMobs = true;
    private int wallAvoidDir = 1;
    private int wallAvoidTicks;
    private final Map<Integer, Long> wallSkipMap = new HashMap<Integer, Long>();
    private int iceCooldown = 100;                 // ticks (100 = 5 seconds)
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
    private long dungeonRunStartMs, bestDungeonRunMs;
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
    private static final int SIG_MIN_HITS = 4;                    // times a sign must be followed by a big hit to be trusted
    private static final int ESCAPE_TICKS = 60;                   // how long to run away (60 = 3 seconds)
    private static final Pattern HP_PATTERN = Pattern.compile("([0-9][0-9.,]*[KkMmBb]?)/([0-9][0-9.,]*[KkMmBb]?)");
    private static final Pattern SINGLE_HP_PATTERN = Pattern.compile("(?<![0-9./])([0-9][0-9.,]*[KkMmBb]?)\\s*\\u2764");
    private static final float BURST_DROP = 0.50F;               // losing this much health in 1 second = big hit, escape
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
    private final double[] dmgHist = new double[60];             // damage taken in each of the last 3 seconds
    private final List<String> deathLog = new ArrayList<String>();
    // v2 extras
    private boolean autoRespawn = true, showHud = true, pickBeacons = true;
    private BlockPos activeBeacon;
    private int beaconTicks, beaconStuckTicks;
    private long beaconScanTick = -1;
    private boolean laser66Done, laser33Done, laser17Done;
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
    private double bossPeakHp = -1;
    // Absolute boss-HP learning for attacks tied to a fixed health value (e.g. T4 Voidgloom near 76M).
    private double tagHp = -1, tagMaxHp = -1, lastObservedBossHp = -1, learnedBurstHp = -1;
    private boolean learnedBurstTriggered;
    private String tagStr = "";
    private final Map<String, Boolean> abilityCache = new HashMap<String, Boolean>();
    // Chat from other players is not a boss sign ("[MVP+] Steve: hi"); boss lines start with [BOSS]
    // v3.10.1: every repeat is POSSESSIVE (++, *+, ?+). The old version backtracked without limit on lines made
    // only of symbols (such as a row of "-" or the box-drawing bar), which froze the whole game on Java 8.
    private static final Pattern PLAYER_CHAT = Pattern.compile("^(?!\\[(?:NPC|BOSS)\\])(Party > |Guild > |Co-op > |From |To )?"
            + "(?:(?:\\[[^\\]]{1,24}+\\]|[^A-Za-z0-9_\\[\\]: ]++) ?+)*+[A-Za-z0-9_]{3,16}+(?: [^A-Za-z0-9: ]{1,3}+)?+: ");

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        loadSettings();
        loadState();
        ClientRegistry.registerKeyBinding(toggle);
        ClientRegistry.registerKeyBinding(next);
        ClientRegistry.registerKeyBinding(dungeonKey);
        ClientRegistry.registerKeyBinding(floorKey);
        ClientRegistry.registerKeyBinding(infoKey);
        ClientRegistry.registerKeyBinding(dumpKey);
        ClientRegistry.registerKeyBinding(pauseKey);
        if (mc.gameSettings != null) mc.gameSettings.pauseOnLostFocus = false;
        ClientCommandHandler.instance.registerCommand(new AutoSlayerCommand());
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent e) {
        if (mc.thePlayer == null) return;
        if (next.isPressed()) {
            type = (type + 1) % MOBS.length;
            inFight = false;
            bossMode = false;
            cachedBoss = null;
            cachedMiniboss = null;
            activeBeacon = null;
            release();
            say("Slayer type: " + NAMES[type]);
            saveState();
        }
        if (floorKey.isPressed()) {
            floorIdx = (floorIdx + 1) % FLOORS.length;
            say("Dungeon floor: " + FLOORS[floorIdx]);
            saveState();
        }
        if (dungeonKey.isPressed()) {
            dungeonMode = !dungeonMode;
            enabled = dungeonMode;
            inFight = false;
            pendingServerDeath = false;
            postDeathCooldownTicks = 0;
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
            wallSkipMap.clear();
            wallAvoidTicks = 0;
            bossSpawnedOnBoard = false;
            paused = false;
            losCache.clear();
            pendingBatphoneCmd = null;
            pendingBatphoneDelay = 0;
            prevTickX = prevTickY = prevTickZ = Double.NaN;
            laserUntilTick = -1;
            laserGuardianNear = false;
            laserGuardianScanTick = -1000;
            voidgloomHitsPhase = false;
            activeHead = null;
            headLookTicks = 0;
            headRetryAfter.clear();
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
            if (!dungeonMode) flushRestore();
            say("Dungeon loop " + (dungeonMode ? "ON, floor " + FLOORS[floorIdx] : "OFF"));
            if (dungeonMode) { startSession(); checkEquipment(); }
        }
        if (infoKey.isPressed()) showStrategy();
        if (dumpKey.isPressed()) dumpWorld();
        if (pauseKey.isPressed() && enabled) {
            paused = !paused;
            pendingBatphoneCmd = null;   // never send a stale menu click after resuming
            release();
            if (paused) flushRestore();
            say(paused ? "PAUSED (session stats kept)" : "RESUMED");
        }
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
        questRequested = false;
        questAttempts = 0;
        pendingBatphoneCmd = null;
        pendingBatphoneDelay = 0;
        pendingServerDeath = false;
        postDeathCooldownTicks = 0;
        prevTickX = prevTickY = prevTickZ = Double.NaN;
        consecutiveDeaths = 0;
        beaconClickDelay = 0;
        world = mc.theWorld;
        wallSkipMap.clear();
        wallAvoidTicks = 0;
        bossSpawnedOnBoard = false;
        paused = false;
        losCache.clear();
        laserUntilTick = -1;
        laserGuardianNear = false;
        laserGuardianScanTick = -1000;
        voidgloomHitsPhase = false;
        activeHead = null;
        headLookTicks = 0;
        headRetryAfter.clear();
        inFight = false;
        if (enabled) { snapshotExistingBeacons(); startSession(); }
        release();
        if (!enabled) flushRestore();   // never leave a wand in your hand after switching off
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
        } catch (Throwable ex) {       // a bug in here must never crash the game
            ex.printStackTrace();
            release();
            if (++errorStreak <= 3 && mc.thePlayer != null) say("Error: " + ex + " (see the game log)");
            if (errorStreak >= 5) { enabled = false; flushRestore(); if (mc.thePlayer != null) say("Stopped after repeated errors"); }
        }
    }

    private void tick() {
        if (mc.thePlayer == null || mc.theWorld == null) {   // loading screen between worlds
            if (!dungeonMode) enabled = false;
            return;
        }
        if (mc.theWorld != world) {
            Arrays.fill(hpHist, 0F);
            prevTickX = prevTickY = prevTickZ = Double.NaN;
            pendingBatphoneCmd = null;
            pendingBatphoneDelay = 0;
            pendingServerDeath = false;
            postDeathCooldownTicks = 0;
            laserUntilTick = -1;
            laserGuardianNear = false;
            laserGuardianScanTick = -1000;
            headRetryAfter.clear();
            cachedBoss = null;
            cachedMiniboss = null;
            activeBeacon = null;
            activeKey = null;
            keyTicks = 0;
            keyStuckTicks = 0;
            ignoredKeys.clear();
            wallSkipMap.clear();
            wallAvoidTicks = 0;
            bossSpawnedOnBoard = false;
            paused = false;
            losCache.clear();
            needFreeChest = false;
            freeChestPos = null;
            freeChestTicks = 0;
            dungeonStarted = false;
            mortClickDelay = 0;
            mortSearchTicks = 0;
            escapeTicks = 0;
            panicTicks = 0;
            counterTicks = 0;
            if (!dungeonMode) { enabled = false; release(); flushRestore(); return; }
            world = mc.theWorld;
        }
        if (sessionStart == 0) sessionStart = System.currentTimeMillis();
        if (paused) { prevTickX = prevTickY = prevTickZ = Double.NaN; pendingServerDeath = false; release(); return; }
        // v3.9: FakePixel/Hypixel kill you on the SERVER: your health is restored and you are teleported to End Spawn,
        // so getHealth() never reaches 0. Three detectors (chat, respawn teleport, vanilla HP) feed ONE deduplicated handler.
        if (mc.thePlayer.getHealth() > 0) {
            float hpFracNow0 = mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth());
            boolean respawnTeleport = false;
            if (!Double.isNaN(prevTickX) && inFight && bossMode && !dungeonMode) {
                double jx = mc.thePlayer.posX - prevTickX, jy = mc.thePlayer.posY - prevTickY, jz = mc.thePlayer.posZ - prevTickZ;
                double jump = Math.sqrt(jx * jx + jy * jy + jz * jz);
                boolean justTeleported = aotvDelay > 0 && aotvDelay >= aotvCooldown - 2;   // our own AOTV hop, not a respawn
                boolean bossGone = cachedBoss == null || cachedBoss.isDead || mc.thePlayer.getDistanceToEntity(cachedBoss) > 35.0;
                if (jump >= 28.0 && !justTeleported && bossGone && prevTickHpFrac < 0.85F && hpFracNow0 >= 0.95F) {
                    respawnTeleport = true;
                }
            }
            prevTickX = mc.thePlayer.posX;
            prevTickY = mc.thePlayer.posY;
            prevTickZ = mc.thePlayer.posZ;
            prevTickHpFrac = hpFracNow0;
            boolean chatDeath = pendingServerDeath;
            String chatReason = pendingDeathReason;
            pendingServerDeath = false;
            pendingDeathReason = "";
            if (chatDeath || respawnTeleport) {
                handlePlayerDeath(false, chatDeath ? chatReason : "respawn teleport");
            }
        }
        if (!enabled) { release(); return; }
        if (mc.thePlayer.getHealth() <= 0) {
            prevTickX = prevTickY = prevTickZ = Double.NaN;
            if (!deathHandled) {   // the death screen lasts many ticks: learn from the death only once
                deathHandled = true;
                handlePlayerDeath(true, "vanilla");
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
        if (sellGuiTicks > 0) {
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
            boolean yours = mc.currentScreen instanceof GuiChest || mc.currentScreen instanceof GuiChat
                    || mc.currentScreen instanceof GuiIngameMenu || mc.currentScreen instanceof GuiInventory;
            if (!yours && ++strayGuiTicks > 60) { strayGuiTicks = 0; mc.displayGuiScreen(null); }
            return;
        }
        strayGuiTicks = 0;
        // v3.9: click the Maddox [OPEN MENU] chat line a few ticks after it arrived (never from the chat thread)
        if (pendingBatphoneCmd != null) {
            if (pendingBatphoneDelay > 0) {
                pendingBatphoneDelay--;
            } else {
                String batCmd = pendingBatphoneCmd;
                pendingBatphoneCmd = null;
                mc.thePlayer.sendChatMessage(batCmd);
            }
        }
        // v3.9: after a server-side death wait ~3s at End Spawn before calling Maddox or moving
        if (postDeathCooldownTicks > 0) {
            postDeathCooldownTicks--;
            tickCounter++;
            release();
            return;
        }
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
        if (tickCounter % 100 == 0) {
            if (!wallSkipMap.isEmpty()) {
                java.util.Iterator<Map.Entry<Integer, Long>> it = wallSkipMap.entrySet().iterator();
                while (it.hasNext()) {
                    if (it.next().getValue() <= tickCounter) it.remove();
                }
            }
            if (!losCache.isEmpty()) {
                java.util.Iterator<Map.Entry<Integer, Long>> lit = losCache.entrySet().iterator();
                while (lit.hasNext()) {
                    long packed = lit.next().getValue().longValue();
                    if (tickCounter - (packed >>> 1) > 20L) lit.remove();
                }
            }
            if (!headRetryAfter.isEmpty()) {
                java.util.Iterator<Map.Entry<Integer, Long>> hit = headRetryAfter.entrySet().iterator();
                while (hit.hasNext()) {
                    if (hit.next().getValue().longValue() <= tickCounter) hit.remove();
                }
            }
        }
        if (tickCounter % 5 == 0) {
            refreshMinibossCache();
        }
        if (tickCounter % 20 == 0) {
            watchHotbar();
            checkManaRecoveryAlert();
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
                if (fightLooksWon()) learn(false);
                else {
                    inFight = false;
                    say("Boss left without dying: fight not counted");
                    if (tickCounter - lastBossLostAlertTick >= 600) {
                        lastBossLostAlertTick = tickCounter;
                        sendWebhook("**Alert** - Boss lock lost mid-fight (" + profileKey + ")");
                    }
                }
            }
            bossMode = boss != null;
            minibossMode = mini;   // a real boss is never a mini-boss; a mini-boss gets its own learned strategy
            if (!bossMode) {       // fight over: drop any dodge or panic left from it
                voidgloomHitsPhase = false;   // a stale Hits flag made normal Endermen burn Soulcry and skip Ice Spray
                laserUntilTick = -1;
                laserGuardianNear = false;
                laserGuardianScanTick = -1000;
                activeHead = null;
                headLookTicks = 0;
                headRetryAfter.clear();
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
                Arrays.fill(dmgHist, 0);
                questCompleteSeen = false;
                voidgloomHitsPhase = false;
                laserUntilTick = -1;
                activeHead = null;
                headLookTicks = 0;
                headRetryAfter.clear();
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
                bossPeakHp = -1;
                laser66Done = false;
                laser33Done = false;
                laser17Done = false;
                snapshotExistingBeacons();
            }
        }
        if (!enabled) { release(); return; }   // a kill/death limit stopped the bot just now
        if (mini) lastMiniTick = tickCounter;
        // Allow profile switch when a fight first starts, but never wipe learned data mid-fight.
        ensureProfile(targetChanged && bossMode);
        if (boss != null) lastSeenBoss = boss;
        if (boss != null && !boss.isDead && mc.thePlayer.getDistanceToEntity(boss) < 25.0) lastNearBossTick = tickCounter;
        if (bossMode && boss != null) {
            brainTick(boss); // watch it every tick, even while dodging or healing
            checkBossThresholds(boss);
            if (nextDodgeTick > 0 && tickCounter >= nextDodgeTick) { // learned hit rhythm
                int iv = bestInterval();
                nextDodgeTick = iv > 0 ? tickCounter + iv * 20L : 0;
                predictedAttack("Timed attack coming");
            }
        }

        // Always check healing FIRST (both HP threshold AND incoming 1-second DPS spike)
        float curHpFrac = mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth());
        float hpThreshold = bossMode ? Math.min(0.9F, healLine() + 0.1F) : Math.min(healBelow, HEAL_BELOW);
        float dpsDrop1s = hpOld > hpNow ? (hpOld - hpNow) / Math.max(1F, mc.thePlayer.getMaxHealth()) : 0F;
        boolean heavyIncoming = dpsDrop1s >= 0.22F && curHpFrac < 0.85F;
        if ((curHpFrac < hpThreshold || heavyIncoming) && healDelay == 0) {
            heal();
            itemUseDelay = 2;
            return;
        }
        // The heal item is recharging and health is still falling in a boss fight: the backup potion is the only heal left
        if (bossMode && healDelay > 0 && potionDelay == 0 && itemUseDelay == 0
                && curHpFrac < Math.max(0.35F, lowLine() + 0.1F) && useItem(healPotion)) {
            potionDelay = 60;
            itemUseDelay = 2;
            return;
        }

        // Priority: pick up the Yang Glyph / beacon thrown by the boss before it explodes.
        // Runs during any real boss fight OR anytime Enderman slayer (type == 3) is active,
        // so it still catches beacons even if the server's boss nametag format didn't trigger bossMode.
        // Yang Glyphs CAN be thrown during Broken Heart Radiation and kill for 1000 x max HP, so never skip them.
        if (pickBeacons && !dungeonMode && ((bossMode && !minibossMode) || type == 3)) {
            boolean realBoss = bossMode && !minibossMode;
            BlockPos beacon = null;
            // In a real boss fight scan every tick; while only farming Endermen scan every 5 ticks (lighter on PojavLauncher)
            if (realBoss || activeBeacon != null || tickCounter - beaconIdleScanTick >= 5) {
                if (!realBoss) beaconIdleScanTick = tickCounter;
                beacon = findBossBeacon(boss != null ? boss : mc.thePlayer, realBoss);
            }
            if (beacon != null) {
                goToBeacon(beacon);
                return;
            }
        } else {
            activeBeacon = null;
        }

        // Voidgloom Seraph T4 Broken Heart Radiation: orbit the boss clockwise at 4.5-6 blocks.
        // Running away puts you out of beam reach, which deals 20% max HP/s true damage.
        if (bossMode && !minibossMode && boss != null && type == 3 && questTier >= 4
                && (tickCounter < laserUntilTick || hasNearbyLaserGuardian(boss))) {
            if (lookAtHeads && curHpFrac >= 0.35F && handleNukekubiHeads(boss)) return;   // glance at 17% head only if HP is safe
            escapeTicks = 0;   // a dodge queued before/during the beams must not fire after them
            panicTicks = 0;
            orbitBossForLasers(boss);
            return;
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
        if (bossMode && !voidgloomHitsPhase && kiteNoHeal && healDelay > 0
                && mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) < 0.32F) {
            if (potionDelay == 0 && useItem(healPotion)) { potionDelay = 60; itemUseDelay = 2; }
            retreat(); // learned from a death: do not trade blows while the heal is recharging
            return;
        }
        if (mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) < lowLine()) {
            if (healDelay > 0 && potionDelay == 0 && useItem(healPotion)) { potionDelay = 60; itemUseDelay = 2; }
            retreat(); // too low: run away while healing and regen bring you back up
            return;
        }

        if (!bossMode && sellDue() && mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) > 0.5F
                && nearestMob(mc.thePlayer, 4.5) == null) {
            startSell();
            return;
        }
        EntityLivingBase target = pickTarget(boss);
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

    /** Chooses what to attack. While the quest board says my boss is up but it is not resolved yet, never stand idle. */
    private EntityLivingBase pickTarget(EntityLivingBase boss) {
        if (bossMode) {
            bossWaitTicks = 0;
            return boss;
        }
        if (bossSpawnedOnBoard && !dungeonMode) {
            bossWaitTicks++;
            if (bossWaitTicks <= 40) return nearestMob(mc.thePlayer, 6.5);
            return nearestUnclaimedMob();
        }
        bossWaitTicks = 0;
        return nearestMob(mc.thePlayer, RANGE);
    }

    /** Nearest mob of the slayer type that does not carry another player's "Spawned by" tag. */
    private EntityLivingBase nearestUnclaimedMob() {
        String me = mc.thePlayer.getName().toLowerCase();
        for (int i = 0; i < 4; i++) {
            EntityLivingBase c = nearestMob(mc.thePlayer, RANGE);
            if (c == null) return null;
            if (!hasOtherOwnerTag(c, me) || hasOwnTag(c, me)) return c;
            foreignCache.add(c.getEntityId());
        }
        return null;
    }

    /** Your boss is remembered until it dies, so the whole world is only scanned when it is missing. */
    private EntityLivingBase findBoss() {
        if (cachedBoss != null) {
            if (!cachedBoss.isDead && cachedBoss.getHealth() > 0 && cachedBoss.worldObj == mc.theWorld
                    && !foreignCache.contains(cachedBoss.getEntityId())) {
                if (!dungeonMode && tickCounter % 20 == 0) {
                    String me = mc.thePlayer.getName().toLowerCase();
                    if (hasOtherOwnerTag(cachedBoss, me) && !hasOwnTag(cachedBoss, me)) {
                        foreignCache.add(cachedBoss.getEntityId());
                        cachedBoss = null;
                    }
                }
                if (cachedBoss != null) return cachedBoss;
            } else {
                cachedBoss = null;
            }
        }
        if (tickCounter % (bossSpawnedOnBoard ? 2 : 5) != 0) return null;
        cachedBoss = scanForBoss();
        return cachedBoss;
    }

    /** True if a "Spawned by: [Rank] <name>" tag names exactly this player (strips rank tags like [VIP+]). */
    private static boolean isSpawnedByMe(String low, String meLower) {
        int idx = low.indexOf("spawned by:");
        if (idx < 0) return false;
        String rest = low.substring(idx + 11).trim();
        // Strip leading rank/prefix tags such as "[vip+] " or "[mvp++] "
        while (rest.startsWith("[")) {
            int close = rest.indexOf(']');
            if (close < 0) break;
            rest = rest.substring(close + 1).trim();
        }
        if (rest.equals(meLower)) return true;
        if (rest.startsWith(meLower)) {
            char next = rest.charAt(meLower.length());
            return !((next >= 'a' && next <= 'z') || (next >= '0' && next <= '9') || next == '_');
        }
        return false;
    }

    /** Collects nearby living mobs matching the active slayer/dungeon class once to avoid O(n^2) world scans. */
    private List<EntityLivingBase> collectNearbyMobs(double maxRange) {
        List<EntityLivingBase> mobs = new ArrayList<EntityLivingBase>();
        Class<?> kind = dungeonMode ? EntityMob.class : MOBS[type];
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en == mc.thePlayer || en.isDead || !(en instanceof EntityLivingBase)) continue;
            if (!kind.isInstance(en)) continue;
            if (((EntityLivingBase) en).getHealth() <= 0) continue;
            if (en.getDistanceToEntity(mc.thePlayer) > maxRange) continue;
            mobs.add((EntityLivingBase) en);
        }
        return mobs;
    }

    /** Collects nearby armor stands / custom-named entities once to avoid nested scans over the full entity list. */
    private List<Entity> collectNearbyTags(double maxRange) {
        List<Entity> tags = new ArrayList<Entity>();
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en.isDead) continue;
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            if (en.getDistanceToEntity(mc.thePlayer) > maxRange) continue;
            tags.add(en);
        }
        return tags;
    }

    /** Finds your real slayer boss (or the active Catacombs floor boss in dungeon mode). */
    private EntityLivingBase scanForBoss() {
        if (dungeonMode) return scanForDungeonBoss();
        String me = mc.thePlayer.getName().toLowerCase();
        List<Entity> tags = collectNearbyTags(44.0);
        List<EntityLivingBase> mobs = collectNearbyMobs(44.0);
        // Pass 1: exact "Spawned by: <me>" armor stand match
        for (Entity en : tags) {
            String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            String low = name.toLowerCase();
            if (isMinibossTagged(name)) continue;
            if (isSpawnedByMe(low, me)) {
                EntityLivingBase boss = resolveTaggedMob(en, true, mobs);
                if (boss != null && !hasNearbyMinibossTag(boss, tags) && !miniCache.contains(boss.getEntityId())) {
                    int t = findNearbyBossTier(boss, tags);
                    if (t > 0) questTier = t;
                    return boss;
                }
            }
        }
        // Pass 2 (Fallback when scoreboard says "Slay the boss!"):
        if (bossSpawnedOnBoard) {
            String expected = BOSS_NAMES[type].toLowerCase();
            EntityLivingBase best = null;
            double bestDist = 28.0;
            for (Entity en : tags) {
                String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
                String low = name.toLowerCase();
                if (isMinibossTagged(name)) continue;
                if (!low.contains(expected) && !(type == 0 && low.contains("atoned horror"))) continue;
                EntityLivingBase cand = resolveTaggedMob(en, true, mobs);
                if (cand == null || hasNearbyMinibossTag(cand, tags) || miniCache.contains(cand.getEntityId())) continue;
                if (hasOtherOwnerTag(cand, me, tags)) continue;
                double d = mc.thePlayer.getDistanceToEntity(cand);
                if (d < bestDist) { bestDist = d; best = cand; }
            }
            if (best != null) {
                int t = findNearbyBossTier(best, tags);
                if (t > 0) questTier = t;
                return best;
            }
        }
        return null;
    }

    /** True if this mob has a "Spawned by: <someone else>" armor stand stacked on it. */
    private boolean hasOtherOwnerTag(EntityLivingBase mob, String meLower) {
        return hasOtherOwnerTag(mob, meLower, mc.theWorld.loadedEntityList);
    }

    private boolean hasOtherOwnerTag(EntityLivingBase mob, String meLower, List<Entity> tags) {
        for (Entity en : tags) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            if (Math.abs(en.posY - mob.posY) > 5.5) continue;
            if (Math.hypot(en.posX - mob.posX, en.posZ - mob.posZ) > 3.5) continue;
            String low = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText()).toLowerCase();
            if (low.contains("spawned by:") && !isSpawnedByMe(low, meLower)) return true;
        }
        return false;
    }

    /** True if this mob has OUR "Spawned by: <me>" armor stand stacked on it. */
    private boolean hasOwnTag(EntityLivingBase mob, String meLower) {
        return hasOwnTag(mob, meLower, mc.theWorld.loadedEntityList);
    }

    private boolean hasOwnTag(EntityLivingBase mob, String meLower, List<Entity> tags) {
        for (Entity en : tags) {
            if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
            if (Math.abs(en.posY - mob.posY) > 5.5) continue;
            if (Math.hypot(en.posX - mob.posX, en.posZ - mob.posZ) > 3.5) continue;
            String low = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText()).toLowerCase();
            if (isSpawnedByMe(low, meLower)) return true;
        }
        return false;
    }

    /** True if any armor stand stacked near this mob has a mini-boss name. */
    private boolean hasNearbyMinibossTag(EntityLivingBase mob, List<Entity> tags) {
        for (Entity en : tags) {
            if (Math.abs(en.posY - mob.posY) > 4.0) continue;
            if (Math.hypot(en.posX - mob.posX, en.posZ - mob.posZ) > 2.5) continue;
            String raw = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (isMinibossTagged(raw)) return true;
        }
        return false;
    }

    /** Checks nearby armor stands for the real slayer boss name and returns its Roman tier if found. */
    private int findNearbyBossTier(EntityLivingBase mob, List<Entity> tags) {
        String expected = BOSS_NAMES[type].toLowerCase();
        for (Entity en : tags) {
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

    /** The mob a name tag belongs to: closest mob of the right class standing directly under the tag. */
    private EntityLivingBase resolveTaggedMob(Entity tag, boolean strictBoss, List<EntityLivingBase> mobs) {
        EntityLivingBase best = null;
        double bestScore = Double.MAX_VALUE;
        double maxHd = strictBoss ? 3.2 : 3.8;
        for (EntityLivingBase en : mobs) {
            if (Math.abs(en.posY - tag.posY) > 5.5) continue;
            double hd = Math.hypot(en.posX - tag.posX, en.posZ - tag.posZ);
            if (hd > maxHd) continue;
            if (petCache.contains(en.getEntityId()) || (!strictBoss && foreignCache.contains(en.getEntityId()))) continue;
            if (!strictBoss && en == ignored && ignoreTicks > 0) continue;
            if (strictBoss && miniCache.contains(en.getEntityId())) continue;
            double score = hd - Math.min(en.getMaxHealth(), 5000.0) * 0.00005;
            if (score < bestScore) { bestScore = score; best = en; }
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
        List<Entity> tags = collectNearbyTags(40.0);
        List<EntityLivingBase> mobs = collectNearbyMobs(40.0);
        for (Entity en : tags) {
            String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (!isMinibossTagged(name)) continue;
            EntityLivingBase mb = resolveTaggedMob(en, false, mobs);
            if (mb != null) {
                cachedMiniboss = mb;
                return mb;
            }
        }
        return null;
    }

    /** Re-scans nearby name tags: which mobs are mini-bosses, pets, or other players' bosses. */
    private void refreshMinibossCache() {
        miniCache.clear();
        petCache.clear();
        foreignCache.clear();
        starredCache.clear();
        dungeonMiniCache.clear();
        dungeonNpcCache.clear();
        String me = mc.thePlayer.getName().toLowerCase();
        List<Entity> tags = collectNearbyTags(48.0);
        List<EntityLivingBase> mobs = dungeonMode ? null : collectNearbyMobs(52.0);
        for (Entity en : tags) {
            String name = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            if (PET_TAG.matcher(name).find()) {
                if (en instanceof EntityLivingBase && !(en instanceof EntityArmorStand)) petCache.add(en.getEntityId());
                continue;
            }
            String low = name.toLowerCase();
            if (!dungeonMode && low.contains("spawned by:") && !isSpawnedByMe(low, me)) {
                EntityLivingBase other = resolveTaggedMob(en, false, mobs);
                if (other != null && other != cachedBoss && !hasOwnTag(other, me, tags)) foreignCache.add(other.getEntityId());
                continue;
            }
            if (!dungeonMode && (low.contains(BOSS_NAMES[type].toLowerCase()) || (type == 0 && low.contains("atoned horror")))) {
                EntityLivingBase bMob = resolveTaggedMob(en, false, mobs);
                if (bMob != null && bMob != cachedBoss && hasOtherOwnerTag(bMob, me, tags) && !hasOwnTag(bMob, me, tags)) {
                    foreignCache.add(bMob.getEntityId());
                }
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
            EntityLivingBase mb = resolveTaggedMob(en, false, mobs);
            if (mb != null) miniCache.add(mb.getEntityId());
        }
    }

    /** Nearest mob of the right kind. In dungeons, weaker mobs count as closer so they die first (fewer attackers). */
    private EntityLivingBase nearestMob(Entity from, double range) {
        EntityLivingBase best = null;
        double bestScore = range + 30.0;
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
            Long skipUntil = wallSkipMap.get(en.getEntityId());
            if (!bossMode && skipUntil != null && skipUntil > tickCounter) continue; // skip mobs recently blocked by walls
            if (petCache.contains(en.getEntityId()) || foreignCache.contains(en.getEntityId())) continue; // pets and other players' bosses
            double d = from.getDistanceToEntity(en);
            if (d >= range) continue;
            EntityLivingBase lv = (EntityLivingBase) en;
            boolean los = !skipWalledMobs || hasLineOfSight(lv);
            if (!bossMode && !dungeonMode && skipWalledMobs && !los && d > 7.5) {
                continue; // ignore mobs far away behind solid walls so bot never rams into walls
            }
            double score = d;
            if (!los) score += dungeonMode ? 12.0 : 24.0; // strongly prefer mobs in clear line of sight
            if (dungeonMode && !bossMode) {
                double rushFactor = Math.max(0.45, 0.72 - 0.04 * Math.min(6, dungeonRuns + dungeonRushBonus));
                score = d * (rushFactor + 0.25 * Math.min(1F, lv.getHealth() / Math.max(1F, lv.getMaxHealth())));
                if (!los) score += 12.0;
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
                    manaSeenTick = tickCounter;
                } catch (NumberFormatException ignored) { }
            }
            return;
        }
        String msg = StringUtils.stripControlCodes(e.message.getUnformattedText());
        chatLog.add(msg);
        while (chatLog.size() > 40) chatLog.removeFirst();
        boolean isPlayerMsg = PLAYER_CHAT.matcher(msg).find();
        String lowAll = msg.toLowerCase();
        // Maddox Batphone [OPEN MENU] clickable chat component: click it ourselves (only for our own quest request)
        if (enabled && !dungeonMode && !isPlayerMsg && mc.thePlayer != null) {
            if (lowAll.contains("open menu")
                    && (questRequested || questGuiTicks > 0 || (autoQuest && !questActive))
                    && tickCounter - lastBatphoneClickTick > 40) {
                String cmd = extractRunCommand(e.message);
                if (cmd != null) {
                    lastBatphoneClickTick = tickCounter;
                    pendingBatphoneCmd = cmd;
                    pendingBatphoneDelay = 3;   // dispatched from tick(), never from the chat event itself
                    questGuiTicks = 300;
                    questClickDelay = 8;
                    questRetryAt = System.currentTimeMillis() + 18000;
                    say("Maddox answered -> opening slayer menu");
                }
            } else if (questRequested && ((mc.currentScreen == null && lowAll.contains("whoa! slow down")) || lowAll.contains("leave your message")
                    || lowAll.contains("not picking up") || lowAll.contains("no answer") || lowAll.contains("line is off"))) {
                questRetryAt = System.currentTimeMillis() + 22000;   // respect the 20s Maddox Batphone cooldown
                questAttempts = Math.max(0, questAttempts - 1);
                say("Maddox Batphone busy/cooldown -> retrying in 22s");
            }
        }
        // Server-side death ("You died", "SLAYER QUEST FAILED!"): handled from tick() because health never hits 0 here
        if (enabled && isSkyBlockSelfDeath(msg, isPlayerMsg)) {
            pendingServerDeath = true;
            pendingDeathReason = lowAll;
        }
        // Safety pause on PM, player mentioning your name, or server kick/limbo
        if (enabled && safetyPauseOnChat && mc.thePlayer != null) {
            String myName = mc.thePlayer.getName().toLowerCase();
            if (msg.startsWith("From ")) {
                stopBot("PM received: " + msg);
                return;
            }
            if (!myName.equals(namePatternFor)) {
                namePatternFor = myName;
                namePattern = Pattern.compile("(?<![a-z0-9_])" + Pattern.quote(myName) + "(?![a-z0-9_])");
            }
            boolean nameWord = namePattern.matcher(lowAll).find();
            if (isPlayerMsg && !lowAll.contains(myName + ":") && nameWord) {
                stopBot("Name mentioned in chat: " + msg);
                return;
            }
            if (!isPlayerMsg && (lowAll.contains("spawned in limbo") || lowAll.contains("a kick occurred")
                    || lowAll.contains("you were kicked"))) {
                stopBot("Limbo/Kick detected: " + msg);
                return;
            }
        }
        // Learn item cooldowns & fix failed heal cooldown
        if (!isPlayerMsg && tickCounter - lastUsedTick <= 20 && !lastUsedItem.isEmpty()) {
            if (lowAll.contains("not enough mana")) {
                if (containsIgnoreCase(lastUsedItem, healItem)) {
                    healDelay = 0;                       // the heal did not fire: allow another try...
                    healNoManaUntil = tickCounter + 30;  // ...but use the backup potion until mana is back
                    healFailMana = mana;
                    healFailTick = tickCounter;
                }
            } else if (lowAll.contains("cooldown")) {
                Matcher cm = COOLDOWN_PATTERN.matcher(msg);
                int sec = 0;
                if (cm.find()) {
                    try { sec = Integer.parseInt(cm.group(1)); } catch (NumberFormatException ignored) { }
                }
                int cdTicks = sec > 0 ? sec * 20 : 20;
                if (containsIgnoreCase(lastUsedItem, healItem)) {
                    healDelay = cdTicks;   // unknown length: wait 1s instead of spamming
                    if (sec >= 2 && sec <= 30) healDelayTicks = Math.max(healDelayTicks, cdTicks);
                } else if (containsIgnoreCase(lastUsedItem, fireWand)) {
                    wandDelay = cdTicks;
                    if (sec >= 1 && sec <= 30) wandCooldown = Math.max(wandCooldown, cdTicks);
                } else if (containsIgnoreCase(lastUsedItem, iceWand)) {
                    iceDelay = cdTicks;
                    if (sec >= 1 && sec <= 30) iceCooldown = Math.max(iceCooldown, cdTicks);
                } else if (containsIgnoreCase(lastUsedItem, orbItem)) {
                    orbDelay = cdTicks;
                    if (sec >= 5 && sec <= 120) orbCooldown = Math.max(orbCooldown, cdTicks);
                } else if (containsIgnoreCase(lastUsedItem, aotvItem)) {
                    aotvDelay = cdTicks;
                } else if (lastUsedIsWeapon()) {
                    swordDelay = cdTicks;
                    if (sec >= 2 && sec <= 15) swordCooldown = Math.max(swordCooldown, cdTicks + 2);
                }
            }
        }
        if (dungeonMode && !isPlayerMsg) {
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
        String up = isPlayerMsg ? "" : msg.toUpperCase(); // other players' chat never changes the quest state
        boolean slayerMsg = up.contains("SLAYER") || up.contains(BOSS_NAMES[type].toUpperCase());
        if (slayerMsg && up.contains("QUEST") && up.contains("STARTED")) {   // SLAYER QUEST STARTED: Revenant Horror IV
            int t = romanTier(up);
            if (t > 0) questTier = t;
            questActive = true;
            questRequested = false;
            questAttempts = 0;
            questGuiTicks = 0;
            if (enabled && mc.currentScreen instanceof GuiChest) closeGuiDelay = 10;   // do not sit behind the menu
        }
        if (questRequested && !isPlayerMsg && lowAll.contains("unknown command")
                && !questCommand.toLowerCase().startsWith("use:") && findSlot("Maddox Batphone") >= 0) {
            questCommand = "use:Maddox Batphone";
            questRetryAt = System.currentTimeMillis() + 500;
            questAttempts = Math.max(0, questAttempts - 1);
            say("Server does not have that quest command -> switched to Maddox Batphone!");
        }
        if (sellGuiTicks > 0 && !sellOpened && !isPlayerMsg && lowAll.contains("cookie")) {
            autoSell = false;
            sellGuiTicks = 0;
            say("Auto sell OFF: the server says you need a Booster Cookie");
        }
        if (slayerMsg && up.contains("QUEST") && up.contains("COMPLETE")) {
            questCompleteSeen = true;
            bossSpawnedOnBoard = false;
            questActive = false;    // boss killed: quest is done, take the next one (same tier)
            questRequested = false;
            lootUntilTick = tickCounter + 120;   // 6s to walk over the boss drops before they despawn
        }
        if (!isPlayerMsg && lowAll.contains("unsuccessful quest has been cleared")) {
            questRetryAt = System.currentTimeMillis() + 15000;   // the boss menu is open now: do not ring the Batphone again
            questGuiTicks = Math.max(questGuiTicks, 160);
        }
        if (slayerMsg && up.contains("QUEST") && up.contains("FAILED")) {
            bossSpawnedOnBoard = false;
            questActive = false;    // died to the boss: the quest failed, retake the SAME tier
            questRequested = false;
        }
        if (bossMode && msg.startsWith("[BOSS]")) {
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
            if (!needJoin && !runFinished && dungeonDelay < 340 && inDungeon() && mc.theWorld != joinWorld) {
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
            String cmd = joinCommand;
            if (joinCommand.contains("%")) {
                try {
                    cmd = String.format(joinCommand, FLOORS[floorIdx]);
                } catch (RuntimeException ex) {
                    cmd = joinCommand;   // a bad format text in settings must not break every tick
                }
            }
            mc.thePlayer.sendChatMessage(cmd);
            joinWorld = mc.theWorld;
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
        if (flat > 1.5) mc.thePlayer.rotationYaw = steerAroundWall(mc.thePlayer.rotationYaw);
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
            sessionDeaths++;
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
        press(mc.gameSettings.keyBindSneak, false);   // never crouch-walk (Final Destination hold from melee)
        sneakTicks = 0;
        keyTicks++;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double dx = target.posX - eyes.xCoord;
        double dy = (target.posY + 0.5) - eyes.yCoord;
        double dz = target.posZ - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        aimYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationYaw = aimYaw;
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));
        boolean needMove = flat > 0.5 || Math.abs(target.posY - mc.thePlayer.posY) > 1.0;
        if (needMove) mc.thePlayer.rotationYaw = steerAroundWall(mc.thePlayer.rotationYaw);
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
                && groundAhead(mc.thePlayer.rotationYaw, Math.min(11.0, flat), 10)
                && wallAvoidTicks == 0 && teleportAimOk() && canTeleportClear(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch, 5.5)) {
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
        aimYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationYaw = aimYaw;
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
        if (flat > 1.5) mc.thePlayer.rotationYaw = steerAroundWall(mc.thePlayer.rotationYaw);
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
                && groundAhead(mc.thePlayer.rotationYaw, Math.min(11.0, flat), 10)
                && wallAvoidTicks == 0 && teleportAimOk() && canTeleportClear(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch, 5.5)) {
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
        String state = paused ? "PAUSED"
                : frac < lowLine() ? "Low HP, waiting"
                : sellGuiTicks > 0 ? "Selling items"
                : needFreeChest ? "Opening free chest"
                : dungeonDelay > 0 ? "Joining / waiting"
                : (dungeonMode && dungeonAutoStart && !dungeonStarted) ? "Starting dungeon"
                : activeBeacon != null ? "Picking beacon"
                : activeKey != null ? "Picking key"
                : (tickCounter < laserUntilTick || laserGuardianNear) ? "LASER PHASE" : escapeTicks > 0 ? "Dodging" : counterTicks > 0 ? "Counter-attack"
                : bossMode ? (voidgloomHitsPhase ? "Boss (HITS)" : "Boss fight") : "Farming";
        String what = dungeonMode ? "Dungeon " + FLOORS[floorIdx] : NAMES[type];
        mc.fontRendererObj.drawStringWithShadow("AutoSlayer ON: " + what + " | " + state, HUD_X, HUD_Y, 0x55FF55);
        String healStatus = healDelay == 0 ? "READY" : ((healDelay + 19) / 20) + "s";
        mc.fontRendererObj.drawStringWithShadow("Heal: " + healStatus + " (at " + Math.round(healBelow * 100)
                + "%) | hit every " + ATTACK_DELAYS[delayIdx] + " ticks"
                + (mana >= 0 && maxMana > 0 ? " | mana " + mana + "/" + maxMana : ""), HUD_X, HUD_Y + 10, healDelay == 0 ? 0x55FF55 : 0xFFFF55);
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
        if (!died && ticks < 100) {   // too short to learn from, but a fast boss kill still counts
            if (!minibossMode) {
                bossKills++;
                sessionKills++;
                sessionFightTicks += ticks;
                consecutiveDeaths = 0;
                appendSessionKill(ticks);
                saveLearning();
                checkStop();
            }
            return;
        }

        if (died) { deaths++; if (!dungeonMode) { consecutiveDeaths++; sessionDeaths++; } } else { bossKills++; consecutiveDeaths = 0; }
        totalFightTicks += ticks;
        if (!died) {
            sessionKills++;
            sessionFightTicks += ticks;
            winStreak++;
            if (winStreak >= 2) {
                if (caution > 0) caution--;
                if (escapeExtra > 0) escapeExtra = Math.max(0, escapeExtra - 15);
                if (tankExtra > 0F) tankExtra = Math.max(0F, tankExtra - 0.10F);
                if (bigHitSize > 0.35F) bigHitSize = Math.max(0.35F, bigHitSize - 0.08F);
                kiteNoHeal = false;
                winStreak = 0;
            }
        }
        appendHistory(died, ticks);
        if (!died) appendSessionKill(ticks);
        String note = "";
        if (died || minFrac < 0.25F) {
            healBelow = Math.min(0.85F, healBelow + 0.1F);
            note = "heal earlier";
        } else if (minFrac > 0.7F) {
            healBelow = Math.max(0.35F, healBelow - 0.05F);
            note = "heal later";
        }
        if (!died) {
            fightTime[0] = ticks;
            delayIdx = 0; // fixed 1-tick base speed (no noisy speed switching)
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

    /** Switches to the memory of the boss you are farming now (saving the old one first). Never wipes data mid-fight. */
    private void ensureProfile(boolean force) {
        if (inFight && !force) return;
        String key = currentKey();
        if (key.equals(profileKey)) return;
        if (!profileKey.isEmpty()) saveLearning();
        profileKey = key;
        resetLearning();
        loadLearning();
        say("Memory for " + key + ": " + bossKills + " kills, " + deaths + " deaths");
        saveState();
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
        bossPeakHp = -1;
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

    /** One line per boss kill in config/autoslayer/sessions.csv (time, tier, fight_seconds, lowest_hp_pct, deaths_so_far). */
    private void appendSessionKill(long ticks) {
        try {
            File f = new File(mc.mcDataDir, "config/autoslayer/sessions.csv");
            f.getParentFile().mkdirs();
            boolean fresh = !f.exists();
            FileWriter w = null;
            try {
                w = new FileWriter(f, true);
                if (fresh) w.write("time,tier,fight_seconds,lowest_hp_pct,deaths_so_far\n");
                w.write(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date()) + ","
                        + questTier + "," + (ticks / 20) + "," + Math.round(minFrac * 100) + "," + sessionDeaths + "\n");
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
                    if (mc.theWorld.getBlockState(p).getBlock() == Blocks.beacon) {
                        ignoredBeacons.add(p);
                    }
                }
            }
        }
    }

    /** True if an ArmorStand is wearing or holding a beacon (Yang Glyph entity). */
    private boolean isBeaconStand(Entity en) {
        if (!(en instanceof EntityArmorStand) || en.isDead) return false;
        EntityArmorStand as = (EntityArmorStand) en;
        Item beaconItem = Item.getItemFromBlock(Blocks.beacon);
        ItemStack head = as.getEquipmentInSlot(4);
        if (head != null && head.getItem() == beaconItem) return true;
        ItemStack hand = as.getHeldItem();
        return hand != null && hand.getItem() == beaconItem;
    }

    /** True if an entity is a falling beacon block. */
    private boolean isBeaconFalling(Entity en) {
        if (!(en instanceof EntityFallingBlock) || en.isDead) return false;
        EntityFallingBlock fb = (EntityFallingBlock) en;
        return fb.getBlock() != null && fb.getBlock().getBlock() == Blocks.beacon;
    }

    /** True if the active beacon still exists as a beacon block, beacon ArmorStand, or falling beacon. */
    private boolean isBeaconStillPresent(BlockPos pos) {
        if (mc.theWorld.getBlockState(pos).getBlock() == Blocks.beacon) return true;
        double bx = pos.getX() + 0.5, by = pos.getY() + 0.5, bz = pos.getZ() + 0.5;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if ((isBeaconStand(en) || isBeaconFalling(en)) && en.getDistance(bx, by, bz) <= 3.0) return true;
        }
        return false;
    }

    /** Live block position of the beacon entity (falling block / armor stand) within 3.5 blocks of an old lock, or null. */
    private BlockPos liveBeaconEntityPos(BlockPos old) {
        double bx = old.getX() + 0.5, by = old.getY() + 0.5, bz = old.getZ() + 0.5;
        Entity best = null;
        double bestD = 3.5;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!isBeaconStand(en) && !isBeaconFalling(en)) continue;
            double d = en.getDistance(bx, by, bz);
            if (d < bestD) { bestD = d; best = en; }
        }
        if (best == null) return null;
        return new BlockPos(Math.floor(best.posX), Math.floor(best.posY), Math.floor(best.posZ));
    }

    /** A beacon block within 3 blocks of the old lock that is not on the ignore list (a thrown glyph that just landed). */
    private BlockPos findLandedBeaconNear(BlockPos old) {
        for (int x = -3; x <= 3; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -3; z <= 3; z++) {
                    BlockPos p = old.add(x, y, z);
                    if (ignoredBeacons.contains(p)) continue;
                    if (mc.theWorld.getBlockState(p).getBlock() == Blocks.beacon) return p;
                }
            }
        }
        return null;
    }

    /** Finds a newly placed beacon block, beacon ArmorStand, or falling beacon (Yang Glyph) near the fight. */
    private BlockPos findBossBeacon(EntityLivingBase anchor, boolean deep) {
        if (activeBeacon != null) {
            BlockPos landed = isBeaconStillPresent(activeBeacon) ? null : findLandedBeaconNear(activeBeacon);
            if (landed != null) {
                activeBeacon = landed;   // the thrown beacon just landed as a block: lock onto it
                beaconTicks = 0;
                return activeBeacon;
            } else if (!isBeaconStillPresent(activeBeacon)) {
                if (tickCounter - lastBeaconSayTick > 40) { lastBeaconSayTick = tickCounter; say("Beacon picked up!"); }
                activeBeacon = null;
                beaconTicks = 0;
                beaconStuckTicks = 0;
            } else if (beaconTicks > 120) {
                ignoredBeacons.add(activeBeacon);
                activeBeacon = null;
                beaconTicks = 0;
                beaconStuckTicks = 0;
            } else {
                if (mc.theWorld.getBlockState(activeBeacon).getBlock() != Blocks.beacon) {
                    BlockPos live = liveBeaconEntityPos(activeBeacon);   // still in flight: follow its real position
                    if (live != null) activeBeacon = live;
                }
                return activeBeacon;
            }
        }
        BlockPos best = null;
        double bestDist = 32.0;
        // 1. Fast check: TileEntities
        for (TileEntity te : mc.theWorld.loadedTileEntityList) {
            if (!(te instanceof TileEntityBeacon)) continue;
            BlockPos pos = te.getPos();
            if (pos == null || ignoredBeacons.contains(pos)) continue;
            if (mc.theWorld.getBlockState(pos).getBlock() != Blocks.beacon) continue;
            double bx = pos.getX() + 0.5, by = pos.getY() + 0.5, bz = pos.getZ() + 0.5;
            double anchorDist = anchor.getDistance(bx, by, bz);
            double playerDist = mc.thePlayer.getDistance(bx, by, bz);
            if (anchorDist > 32.0 && playerDist > 32.0) continue;
            if (!deep && playerDist > 10.0) continue;
            if (playerDist < bestDist) {
                bestDist = playerDist;
                best = pos;
            }
        }
        // 2. Fast check: Beacon ArmorStands or FallingBlocks (Yang Glyph entities)
        if (best == null) {
            for (Entity en : mc.theWorld.loadedEntityList) {
                if (!isBeaconStand(en) && !isBeaconFalling(en)) continue;
                if (Math.abs(en.posY - mc.thePlayer.posY) > 10.0) continue;
                if (!deep && mc.thePlayer.getDistanceToEntity(en) > 10.0) continue;
                BlockPos pos = new BlockPos(Math.floor(en.posX), Math.floor(en.posY), Math.floor(en.posZ));
                if (ignoredBeacons.contains(pos)) continue;
                double playerDist = mc.thePlayer.getDistanceToEntity(en);
                if (playerDist < bestDist) {
                    bestDist = playerDist;
                    best = pos;
                }
            }
        }
        // 3. Reliable block scan every 6 ticks around the anchor (boss or player). It looks at ~26,000 blocks,
        //    so it runs less often (v3.10.1) to keep phones smooth; steps 1 and 2 above still react every tick.
        if (deep && best == null && tickCounter - beaconScanTick >= 6) {
            beaconScanTick = tickCounter;
            int cx = (int) Math.floor(anchor.posX);
            int cy = (int) Math.floor(anchor.posY);
            int cz = (int) Math.floor(anchor.posZ);
            int rr = 22;
            for (int x = cx - rr; x <= cx + rr; x++) {
                for (int y = cy - 6; y <= cy + 6; y++) {
                    for (int z = cz - rr; z <= cz + rr; z++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        if (mc.theWorld.getBlockState(pos).getBlock() != Blocks.beacon) continue;
                        if (ignoredBeacons.contains(pos)) continue;
                        double playerDist = mc.thePlayer.getDistance(x + 0.5, y + 0.5, z + 0.5);
                        if (playerDist < bestDist) {
                            bestDist = playerDist;
                            best = pos;
                        }
                    }
                }
            }
        }
        if (best != null) {
            activeBeacon = best;
            beaconTicks = 0;
            beaconStuckTicks = 0;
            aotvAimed = false;
            if (tickCounter - lastBeaconSayTick > 40) { lastBeaconSayTick = tickCounter; say("Beacon detected at " + best.getX() + "," + best.getY() + "," + best.getZ() + "! Going to pick it up"); }
        }
        return activeBeacon;
    }

    /** Runs/teleports directly to the boss's thrown beacon to touch and defuse it. */
    private void goToBeacon(BlockPos pos) {
        press(mc.gameSettings.keyBindSneak, false);   // crouching slows you and blocks the beacon click
        sneakTicks = 0;
        beaconTicks++;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double tx = pos.getX() + 0.5;
        double ty = pos.getY() + 0.5;
        double tz = pos.getZ() + 0.5;
        double dx = tx - eyes.xCoord;
        double dy = ty - eyes.yCoord;
        double dz = tz - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        aimYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationYaw = aimYaw;
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));

        if (beaconClickDelay > 0) beaconClickDelay--;
        if (dist <= 3.5 && beaconClickDelay == 0 && pendingRestoreTicks == 0 && mc.theWorld.getBlockState(pos).getBlock() == Blocks.beacon) {
            mc.thePlayer.swingItem();
            mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld, mc.thePlayer.getHeldItem(),
                    pos, EnumFacing.UP, new Vec3(tx, ty, tz));
            beaconClickDelay = 10;
        }
        boolean needMove = flat > 0.35 || Math.abs(pos.getY() - mc.thePlayer.posY) > 1.0;
        if (needMove) mc.thePlayer.rotationYaw = steerAroundWall(mc.thePlayer.rotationYaw);
        boolean wantMove = needMove && groundAhead(mc.thePlayer.rotationYaw, 1.2, 4);
        boolean above = pos.getY() - mc.thePlayer.posY > 0.5;
        press(mc.gameSettings.keyBindForward, wantMove);
        press(mc.gameSettings.keyBindSprint, wantMove);
        if (wantMove && !mc.thePlayer.isSprinting() && !mc.thePlayer.isCollidedHorizontally) {
            mc.thePlayer.setSprinting(true);
        }
        press(mc.gameSettings.keyBindBack, false);
        press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally || (above && flat < 4.0));

        double moved = Math.abs(mc.thePlayer.posX - lastX) + Math.abs(mc.thePlayer.posZ - lastZ);
        lastX = mc.thePlayer.posX;
        lastZ = mc.thePlayer.posZ;
        beaconStuckTicks = (needMove && moved < 0.03) ? beaconStuckTicks + 1 : 0;
        if (beaconStuckTicks > 12) {
            if (beaconStuckTicks % 16 == 0) strafeRight = !strafeRight;
            press(mc.gameSettings.keyBindRight, strafeRight);
            press(mc.gameSettings.keyBindLeft, !strafeRight);
            press(mc.gameSettings.keyBindJump, true);
        } else {
            press(mc.gameSettings.keyBindRight, false);
            press(mc.gameSettings.keyBindLeft, false);
        }

        // Teleport toward a far beacon using AOTV if safe ground is ahead
        if (aotvDelay == 0 && dist > aotvDistance && findSlot(aotvItem) >= 0
                && groundAhead(mc.thePlayer.rotationYaw, Math.min(11.0, flat), 10)
                && wallAvoidTicks == 0 && teleportAimOk() && canTeleportClear(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch, 5.5)) {
            if (aotvAimed) {
                useItem(aotvItem);
                aotvAimed = false;
                aotvDelay = aotvCooldown;
                beaconStuckTicks = 0;
            } else {
                aotvAimed = true;
            }
        } else {
            aotvAimed = false;
        }
    }

    private void fight(EntityLivingBase t) {
        if (!bossMode && !dungeonMode && tickCounter % 10 == 0) {
            String me = mc.thePlayer.getName().toLowerCase();
            if (hasOtherOwnerTag(t, me) && !hasOwnTag(t, me)) {
                foreignCache.add(t.getEntityId());
                release();
                return;
            }
        }
        int slot = findSword();
        if (slot >= 0 && pendingRestoreTicks == 0) {
            mc.thePlayer.inventory.currentItem = slot;
        }
        // T3/T4 Voidgloom Nukekubi Fixation: briefly glance at floating skull heads to break them
        if (lookAtHeads && bossMode && !minibossMode && type == 3 && questTier >= 3 && !voidgloomHitsPhase
                && mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) >= 0.25F) {
            if (handleNukekubiHeads(t)) return;
        }

        // Aim at the middle of the mob's body (Endermen are tall)
        AxisAlignedBB bb = t.getEntityBoundingBox();
        if (bb == null) return;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double dx = (bb.minX + bb.maxX) / 2 - eyes.xCoord;
        double dy = (bb.minY + bb.maxY) / 2 - eyes.yCoord;
        double dz = (bb.minZ + bb.maxZ) / 2 - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);
        aimYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationYaw = aimYaw;
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));

        // Distance from your eyes to the closest point of the mob's body
        Vec3 near = new Vec3(clamp(eyes.xCoord, bb.minX, bb.maxX),
                clamp(eyes.yCoord, bb.minY, bb.maxY), clamp(eyes.zCoord, bb.minZ, bb.maxZ));
        double reach = eyes.distanceTo(near);

        double hold = 1.8;
        boolean backUp = false;
        if (bossMode) {
            updateGoal();
            boolean ready = memoryReady() && goalCell >= 0;
            hold = ready && goalCell / 8 == 0 ? 1.5 : 2.4;   // learned: stand very close, or just inside melee range
            backUp = ready && goalCell / 8 == 1 && reach < 1.3;
        }
        boolean wantMove = reach > hold;
        boolean targetVisible = hasLineOfSight(t);
        if (wantMove && (reach > 3.2 || !targetVisible)) {
            mc.thePlayer.rotationYaw = steerAroundWall(mc.thePlayer.rotationYaw);
        } else {
            wallAvoidTicks = 0;
        }
        if (!groundAhead(mc.thePlayer.rotationYaw, 1.2, 4)) wantMove = false; // don't walk off the edge
        boolean above = bb.minY - mc.thePlayer.posY > 0.5;
        press(mc.gameSettings.keyBindForward, wantMove);
        press(mc.gameSettings.keyBindSprint, wantMove && sprintResetTicks <= 0);   // W-tap: dropped briefly
        if (sprintResetTicks > 0) sprintResetTicks--;
        if (wantMove && sprintResetTicks <= 0 && !mc.thePlayer.isSprinting() && !mc.thePlayer.isCollidedHorizontally) {
            mc.thePlayer.setSprinting(true);
        }
        press(mc.gameSettings.keyBindBack, backUp);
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
        } else if (bossMode && reach <= 5.0 && memoryReady() && goalCell >= 0) {
            steerByMemory();   // walk around the boss to the spot where it has hurt you least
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
        if (bossMode && minibossMode && stuckTicks > 100) {
            ignored = t;           // an unreachable mini-boss: leave it alone for 10 seconds
            ignoreTicks = 200;
            cachedMiniboss = null;
            inFight = false;       // not a real fight, so nothing is learned from it
            stuckTicks = 0;
        }
        if (!bossMode && stuckTicks > (targetVisible ? 30 : 18)) {
            ignored = t;       // skip wall-blocked or unreachable mob fast
            ignoreTicks = 120;
            wallSkipMap.put(t.getEntityId(), tickCounter + 240L);
            wallAvoidTicks = 0;
            stuckTicks = 0;
        }

        if (attackDelay == 0 && reach <= 3.3 && pendingRestoreTicks == 0) {
            mc.thePlayer.swingItem();
            mc.playerController.attackEntity(mc.thePlayer, t);
            // Max speed on normal mobs; on the boss add 0-1 ticks of human-like jitter to the rhythm
            attackDelay = (!bossMode || counterTicks > 0 || voidgloomHitsPhase) ? 1 : ATTACK_DELAYS[delayIdx];
            if (bossMode) {
                attackCount++;
                // 1.8-style blocking: every 3rd swing, raise the sword to reduce incoming damage.
                // Only on swords WITHOUT a RIGHT CLICK ability so this never fires an ability by accident.
                if (attackCount % 3 == 0 && reach <= 3.2 && slot >= 0
                        && mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) > 0.45F) {
                    ItemStack weapon = mc.thePlayer.inventory.getStackInSlot(slot);
                    // hasRightClickText also sees teleport abilities, which hasAbility hides: those must never be right-clicked
                    if (weapon != null && weapon.getItem() instanceof ItemSword && !hasRightClickText(weapon)) {
                        mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, weapon);
                    }
                }
                if (attackCount % 25 == 0) sprintResetTicks = 3; // W-tap so hits keep their knockback/sprint bonus
            }
        }

        // Travel: teleport toward a far target. Aim for one tick first so the server has the right angle.
        if (aotvDelay == 0 && reach > aotvDistance && findSlot(aotvItem) >= 0
                && groundAhead(mc.thePlayer.rotationYaw, 11.0, 10)
                && wallAvoidTicks == 0 && teleportAimOk() && canTeleportClear(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch, 5.5)) {
            if (aotvAimed) {
                useItem(aotvItem);
                aotvAimed = false;
                aotvDelay = aotvCooldown;
                stuckTicks = 0;
            } else {
                aotvAimed = true;
            }
        } else {
            aotvAimed = false;
        }

        // Armor sneak ability. Final Destination (4/4) only works WHILE crouching, so hold it for the whole melee.
        boolean fdSet = (type == 3) && isWearingFinalDestination();
        if (fdSet) {
            boolean holdFdSneak = bossMode && (reach <= 3.8 || (reach <= 4.5 && !wantMove));
            press(mc.gameSettings.keyBindSneak, holdFdSneak);
        } else if (sneakDelay == 0 && sneakTicks == 0 && reach <= SWORD_ABILITY_RANGE && hasSneakArmor()) {
            sneakDelay = SNEAK_COOLDOWN;
            sneakTicks = SNEAK_TICKS;
        }

        // Use at most ONE hotbar utility item every 2 ticks so the server never drops rapid slot swaps.
        // On normal mobs, only use AoE (Fire Veil) & sword ability so we don't waste time swapping to Ice Spray / Orb.
        if (itemUseDelay == 0) {
            boolean useHeavy = bossMode || (dungeonMode && dungeonMiniCache.contains(t.getEntityId()));
            boolean iceImmune = bossMode && !minibossMode && type == 3;   // Voidgloom Seraph is immune to Ice Spray
            if (voidgloomHitsPhase && manaOk() && slot >= 0 && swordDelay == 0 && reach <= SWORD_ABILITY_RANGE
                    && hasAbility(mc.thePlayer.inventory.getStackInSlot(slot), RIGHT_CLICK_TEXT)) {
                swordDelay = swordCooldown;
                useSlot(slot); // Katana Soulcry (+Ferocity) first during the 100-hit Malevolent Hitshield
                itemUseDelay = 2;
            } else if (!voidgloomHitsPhase && !iceImmune && useHeavy && iceDelay == 0 && manaOk() && reach <= 8.0 && findSlot(iceWand) >= 0) {
                iceDelay = iceCooldown;
                useItem(iceWand);
                itemUseDelay = 2;
            } else if (!voidgloomHitsPhase && wandDelay == 0 && manaOk() && mc.thePlayer.getDistanceToEntity(t) <= 5.0 && findSlot(fireWand) >= 0) {
                wandDelay = wandCooldown;   // Fire Veil is skipped in the Hitshield phase to keep mana for Soulcry and healing
                useItem(fireWand);
                itemUseDelay = 2;
            } else if (useHeavy && orbDelay == 0 && manaOk() && findSlot(orbItem) >= 0) {
                orbDelay = orbCooldown;
                useItem(orbItem);
                itemUseDelay = 2;
            } else if (manaOk() && slot >= 0 && swordDelay == 0 && reach <= SWORD_ABILITY_RANGE
                    && hasAbility(mc.thePlayer.inventory.getStackInSlot(slot), RIGHT_CLICK_TEXT)) {
                swordDelay = swordCooldown;
                useSlot(slot);
                itemUseDelay = 2;
            }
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
        nextDodgeTick = iv > 0 ? tickCounter + iv * 20L - 40 - 10L * caution - dodgeLeadTicks : 0; // start running early (adapts every fight)
        for (Map.Entry<String, Long> en : recentSig.entrySet()) {
            if (tickCounter - en.getValue() <= SIG_WINDOW) {
                int[] st = sig.get(en.getKey());
                if (st != null && st[1] < st[0]) st[1]++;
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
            if (sig.size() >= 400 && !evictSign()) return;
            st = new int[2];
            sig.put(key, st);
        }
        if (!fresh) return;
        st[0]++;
        if (voidgloomHitsPhase) return;
        if (key.equals("SWING") || key.equals("SCREAM") || key.equals("TELEPORT") || key.startsWith("TAG:")) return;
        if (st[1] >= SIG_MIN_HITS && st[1] * 10 >= st[0] * 7 && escapeTicks == 0) {
            predictedAttack("Known attack sign");
        }
    }

    private int knownSigns() {
        int n = 0;
        for (int[] st : sig.values()) if (st[1] >= SIG_MIN_HITS && st[1] * 10 >= st[0] * 7) n++;
        return n;
    }

    /** Looks for real-time animation, gaze, and motion telegraphs from the boss each tick. */
    private void watchBoss(EntityLivingBase boss) {
        boolean sw = boss.isSwingInProgress;
        if (sw && !bSwing) signal("SWING");
        bSwing = sw;
        if (boss instanceof EntityEnderman) {
            boolean sc = ((EntityEnderman) boss).isScreaming();
            if (sc && !bScream) signal("SCREAM");
            bScream = sc;
        }
        // Leap / vertical launch telegraph
        if (!boss.onGround && boss.motionY > 0.35) {
            signal("TELEGRAPH:LEAP");
        }
        // Gaze-lock telegraph: boss staring straight at you while winding up
        double dx = mc.thePlayer.posX - boss.posX;
        double dz = mc.thePlayer.posZ - boss.posZ;
        double angleToMe = wrap360(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        double headDiff = Math.abs(((angleToMe - wrap360(boss.rotationYawHead) + 540.0) % 360.0) - 180.0);
        if (headDiff < 18.0 && mc.thePlayer.getDistanceToEntity(boss) < 10.0) {
            gazeLockTicks++;
            if (gazeLockTicks == 15 && stillTicks >= 6) {
                signal("TELEGRAPH:GAZE_WINDUP");
            }
        } else {
            gazeLockTicks = 0;
        }
        // Sudden acceleration / lunge telegraph
        double speed = Math.hypot(boss.motionX, boss.motionZ);
        if (speed > 0.55 && lastBossSpeed < 0.2 && radialAvg > 0.05) {
            signal("TELEGRAPH:LUNGE");
        }
        lastBossSpeed = speed;

        String tags = tagText(boss);
        if (!tags.equals(lastTags)) {
            lastTags = tags;
            signal("TAG:" + tags);
        }
        updateThreatScore(boss);
    }

    /** Computes a live 0.0-1.0 threat score from boss state, timer, and telegraphs, triggering early dodges. */
    private void updateThreatScore(EntityLivingBase boss) {
        if (voidgloomHitsPhase) return;
        double threat = 0.0;
        // 1. Approaching learned hit interval
        if (nextDodgeTick > 0) {
            long ticksLeft = nextDodgeTick - tickCounter;
            if (ticksLeft > 0 && ticksLeft <= 30 + dodgeLeadTicks) {
                threat += 0.45 * (1.0 - (double) ticksLeft / (30.0 + dodgeLeadTicks));
            }
        }
        // 2. Boss in a historically painful movement state
        double totD = 0, totT = 0;
        for (int i = 0; i < 7; i++) { totD += stateDmg[i]; totT += stateTicks[i]; }
        double avgRate = totT > 0 ? Math.max(totD / totT, 0.0002) : 0.0005;
        if (stateTicks[bState] >= 30) {
            double curRate = stateDmg[bState] / stateTicks[bState];
            if (curRate > avgRate * 1.5) threat += 0.35;
        }
        // 3. High-confidence dangerous next-state prediction
        if (predictedState >= 0 && stateTicks[predictedState] >= 30) {
            double predRate = stateDmg[predictedState] / stateTicks[predictedState];
            if (predRate > avgRate * 1.6) threat += 0.35;
        }
        // 4. Physical windup cues
        if (gazeLockTicks >= 12 && stillTicks >= 6) threat += 0.25;
        if (boss.isSwingInProgress && mc.thePlayer.getDistanceToEntity(boss) < 5.0) threat += 0.2;

        currentThreat = Math.min(1.0, threat);
        float hpFrac = mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth());
        if (currentThreat >= 0.92 && hpFrac < 0.75F && escapeTicks == 0 && panicTicks == 0 && tickCounter - lastTelegraphDodge > 120) {
            lastTelegraphDodge = tickCounter;
            predictedAttack("High threat (" + Math.round(currentThreat * 100) + "%)");
            if (tickCounter >= laserUntilTick && escapeTicks > 25) escapeTicks = 25; // keep threat dodges snappy without cutting laser phase
        }
    }

    /** Evaluates whether the dodge that just finished prevented damage, and adapts dodge timing. */
    private void evaluateDodge() {
        if (!wasDodging) return;
        wasDodging = false;
        if (dodgeDmgTaken >= 0.20) {
            dodgeLeadTicks = Math.min(30, dodgeLeadTicks + 5);
            cleanDodgeStreak = 0;
            say("Hit during dodge: dodging earlier next time (lead +" + dodgeLeadTicks + "t)");
        } else if (dodgeDmgTaken < 0.05) {
            cleanDodgeStreak++;
            if (cleanDodgeStreak >= 3 && dodgeLeadTicks > 0) {
                dodgeLeadTicks = Math.max(0, dodgeLeadTicks - 2);
                cleanDodgeStreak = 0;
            }
        }
        dodgeDmgTaken = 0.0;
    }

    /** Baseline max HP for Voidgloom Seraph tiers when the server tag only shows current HP ("192M"). */
    private double knownBossMaxHp() {
        if (type == 3 && !minibossMode) {
            if (questTier == 1) return 300000.0;
            if (questTier == 2) return 12000000.0;
            if (questTier == 3) return 50000000.0;
            if (questTier == 4) return 210000000.0;
        }
        return -1;
    }

    /** True if an overhead tag belongs to the active boss/mini-boss (never a normal mob like "[Lv85] Voidling Fanatic"). */
    private boolean isOwnBossHpTag(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        if (minibossMode) return isMinibossTagged(raw);
        String low = raw.toLowerCase();
        if (low.contains("[lv")) return false;
        if (isMinibossTagged(raw)) return false;
        if (dungeonMode) return isDungeonBossName(low);
        String expected = BOSS_NAMES[type].toLowerCase();
        return low.contains(expected) || (type == 0 && low.contains("atoned horror"));
    }

    /** One pass over the name tags around the boss gives both its health text and its tag fingerprint. */
    private void scanTags(EntityLivingBase boss) {
        if (boss == tagBossRef && tickCounter - tagScanTick < 5) return;
        tagBossRef = boss;
        tagScanTick = tickCounter;
        TreeSet<String> set = new TreeSet<String>();
        double frac = -1;
        double currentHp = -1, maximumHp = -1;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!en.hasCustomName() || en.getDistanceToEntity(boss) > 4.5) continue;
            if (Math.abs(en.posY - boss.posY) > 5.5) continue;
            String raw = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
            boolean bossTag = isOwnBossHpTag(raw);
            if (bossTag && frac < 0) {
                Matcher m = HP_PATTERN.matcher(raw);
                if (m.find()) {
                    try {
                        maximumHp = parseNum(m.group(2));
                        currentHp = parseNum(m.group(1));
                        if (maximumHp > 0) frac = Math.min(1.0, currentHp / maximumHp);
                    } catch (NumberFormatException ignored) { }
                } else {
                    Matcher sm = SINGLE_HP_PATTERN.matcher(raw);
                    if (sm.find()) {
                        try {
                            currentHp = parseNum(sm.group(1));
                            if (currentHp > bossPeakHp) bossPeakHp = currentHp;
                            double knownMax = knownBossMaxHp();
                            maximumHp = Math.max(bossPeakHp, knownMax);
                            if (maximumHp > 0) frac = Math.min(1.0, currentHp / maximumHp);
                        } catch (NumberFormatException ignored) { }
                    }
                }
            }
            if (en == boss) continue;
            if (!bossTag && !raw.toLowerCase().contains("spawned by:")) continue;
            if (!hasLetter(raw)) continue;
            String t = norm(raw);
            if (!t.isEmpty()) set.add(t);
        }
        boolean hits = false;
        for (String s : set) {
            if (HITS_PATTERN.matcher(s).find()) { hits = true; break; }
        }
        voidgloomHitsPhase = (type == 3 && !minibossMode && hits);
        tagFrac = frac;
        tagHp = currentHp;
        tagMaxHp = maximumHp;
        String out = set.toString();
        tagStr = out.length() > 80 ? out.substring(0, 80) : out;
    }

    private String tagText(EntityLivingBase boss) {
        scanTags(boss);
        return tagStr;
    }

    /** Text without numbers, so "HP 5M/6M" and "HP 4M/6M" look the same. */
    private static boolean hasLetter(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) return true;
        }
        return false;
    }

    private String norm(String t) {
        t = NORM_PATTERN.matcher(t).replaceAll("").trim();
        return t.length() > 60 ? t.substring(0, 60) : t;
    }

    /** Watches the boss health and reacts to configured or learned danger spots. */
    private void checkBossThresholds(EntityLivingBase boss) {
        double f = bossFraction(boss);
        if (tagHp > 0 && learnedBurstHp > 0 && !learnedBurstTriggered) {
            if (lastObservedBossHp > learnedBurstHp && tagHp <= learnedBurstHp) {
                learnedBurstTriggered = true;
                predictedAttack("Learned dangerous boss HP phase near " + Math.round(learnedBurstHp / 1000000.0) + "M");
            }
        }
        if (tagHp > 0) lastObservedBossHp = tagHp;
        if (f < 0) return;
        // Voidgloom Seraph: 66.7% and 33.3% are Malevolent Hitshields (keep hitting with Soulcry).
        // Broken Heart Radiation (lasers) is T4-only at 83.3%, 50.0% and 16.7% HP and lasts 8s.
        // Fleeing out of beam reach deals 20% max HP/s true damage, so tick() orbits the boss instead.
        if (type == 3 && !minibossMode && questTier >= 4) {
            if (!laser66Done && lastBossFrac > 0.84 && f <= 0.84) {
                laser66Done = true;
                laserUntilTick = Math.max(laserUntilTick, tickCounter + laser66Ticks);
                if (healDelay == 0) { heal(); itemUseDelay = 2; }
                say("Voidgloom 83% Broken Heart Radiation (orbiting the boss)");
            }
            if (!laser33Done && lastBossFrac > 0.51 && f <= 0.51) {
                laser33Done = true;
                laserUntilTick = Math.max(laserUntilTick, tickCounter + laser66Ticks);
                if (healDelay == 0) { heal(); itemUseDelay = 2; }
                say("Voidgloom 50% Broken Heart Radiation (orbiting the boss)");
            }
            if (!laser17Done && lastBossFrac > 0.18 && f <= 0.18) {
                laser17Done = true;
                laserUntilTick = Math.max(laserUntilTick, tickCounter + laser33Ticks);
                if (healDelay == 0) { heal(); itemUseDelay = 2; }
                say("Voidgloom 17% Broken Heart Radiation (orbiting the boss)");
            }
        }
        for (int th : BOSS_ESCAPE_PERCENT) tryEscape(th, f);
        for (int b = 1; b <= 18; b++) {
            if (hitCounts[b] >= LEARN_MIN_HITS) tryEscape(b * 5 + LEARN_LEAD + caution, f);
        }
        lastBossFrac = f;
    }

    /** True if the player wears all 4 Final Destination pieces (their bonus only works while sneaking). */
    private boolean isWearingFinalDestination() {
        int pieces = 0;
        for (ItemStack piece : mc.thePlayer.inventory.armorInventory) {
            if (piece == null) continue;
            String n = StringUtils.stripControlCodes(piece.getDisplayName()).toLowerCase();
            if (n.contains("final destination")) pieces++;
        }
        return pieces >= 4;
    }

    /** True if a skull ArmorStand belongs to a Power Orb (Mana Flux, Overflux, Plasmaflux) and not to a Nukekubi head. */
    private boolean isPowerOrbSkull(Entity stand) {
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en == stand || en.isDead || !en.hasCustomName()) continue;
            if (en.getDistanceToEntity(stand) > 2.2) continue;
            String low = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText()).toLowerCase();
            if (low.contains("flux") || low.contains("radiant") || low.contains("power orb")) return true;
        }
        return false;
    }

    /** True if the weapon (not a wand/orb) was the last item used, so its cooldown message can be learned. */
    private boolean lastUsedIsWeapon() {
        if (containsIgnoreCase(lastUsedItem, weaponItem) || lastUsedItem.contains("katana")) return true;
        int sw = findSword();
        if (sw < 0) return false;
        ItemStack st = mc.thePlayer.inventory.getStackInSlot(sw);
        return st != null && lastUsedItem.equals(StringUtils.stripControlCodes(st.getDisplayName()).toLowerCase());
    }

    /** True if Voidgloom Seraph T4 has a live Broken Heart Radiation Guardian beam entity near it (checked every 2 ticks). */
    private boolean hasNearbyLaserGuardian(EntityLivingBase boss) {
        if (boss == null || mc.theWorld == null) return false;
        if (tickCounter - laserGuardianScanTick < 2) return laserGuardianNear;
        laserGuardianScanTick = tickCounter;
        boolean found = false;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en instanceof EntityGuardian && !en.isDead && en.getDistanceToEntity(boss) <= 12.0) {
                found = true;
                break;
            }
        }
        laserGuardianNear = found;
        return found;
    }

    /** Orbits clockwise at 4.5-6.0 blocks during Broken Heart Radiation: beams are dodged and you stay in beam reach. */
    private void orbitBossForLasers(EntityLivingBase boss) {
        if (boss == null) return;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double dx = boss.posX - eyes.xCoord;
        double dz = boss.posZ - eyes.zCoord;
        double flat = Math.sqrt(dx * dx + dz * dz);
        float faceYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        mc.thePlayer.rotationYaw = faceYaw;
        mc.thePlayer.rotationPitch = 0F;
        // Facing the boss, strafing LEFT moves clockwise (matches the beam rotation)
        boolean moveLeft = groundAhead(faceYaw - 90F, 1.4, 4) && !isWallAhead(faceYaw - 90F, 1.2);
        boolean moveForward = flat > 6.0 && groundAhead(faceYaw, 1.2, 4);
        boolean moveBack = flat < 4.2 && groundAhead(faceYaw + 180F, 1.2, 4);
        press(mc.gameSettings.keyBindSneak, false);   // full strafe speed while orbiting
        press(mc.gameSettings.keyBindLeft, moveLeft);
        press(mc.gameSettings.keyBindRight, !moveLeft && groundAhead(faceYaw + 90F, 1.4, 4));
        press(mc.gameSettings.keyBindForward, moveForward);
        press(mc.gameSettings.keyBindBack, moveBack);
        press(mc.gameSettings.keyBindSprint, moveForward);
        // A regular hop clears low rotating beams and ledges
        press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally || (tickCounter % 14 == 0 && mc.thePlayer.onGround));
    }

    /** Looks directly at Voidgloom Nukekubi floating heads for up to 18 ticks (0.9s; the server needs 0.5s of gaze). */
    private boolean handleNukekubiHeads(EntityLivingBase boss) {
        if (activeHead != null) {
            if (activeHead.isDead || activeHead.worldObj != mc.theWorld || headLookTicks <= 0) {
                if (!activeHead.isDead) headRetryAfter.put(activeHead.getEntityId(), Long.valueOf(tickCounter + 40L));
                activeHead = null;
                headLookTicks = 0;
            } else {
                headLookTicks--;
                // Stand still but keep the Final Destination crouch
                press(mc.gameSettings.keyBindJump, false);
                press(mc.gameSettings.keyBindForward, false);
                press(mc.gameSettings.keyBindBack, false);
                press(mc.gameSettings.keyBindLeft, false);
                press(mc.gameSettings.keyBindRight, false);
                press(mc.gameSettings.keyBindSprint, false);
                press(mc.gameSettings.keyBindSneak, isWearingFinalDestination());
                Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
                double yOff = (activeHead instanceof EntityArmorStand && ((EntityArmorStand) activeHead).isSmall()) ? 0.75 : 1.5;
                double dx = activeHead.posX - eyes.xCoord;
                double dy = (activeHead.posY + yOff) - eyes.yCoord;
                double dz = activeHead.posZ - eyes.zCoord;
                double flat = Math.sqrt(dx * dx + dz * dz);
                mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
                mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, flat));
                return true;
            }
        }
        if (tickCounter % 4 != 0) return false;
        Entity best = null;
        double bestDist = 18.0;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityArmorStand) || en.isDead || en.hasCustomName()) continue;
            Long retryAt = headRetryAfter.get(Integer.valueOf(en.getEntityId()));
            if (retryAt != null && tickCounter < retryAt.longValue()) continue;
            ItemStack helm = ((EntityArmorStand) en).getEquipmentInSlot(4);
            if (helm == null || !(helm.getItem() instanceof ItemSkull)) continue;
            if (en.getDistanceToEntity(boss) > 20.0) continue;
            if (isPowerOrbSkull(en)) continue;
            double d = mc.thePlayer.getDistanceToEntity(en);
            if (d < bestDist) { bestDist = d; best = en; }
        }
        if (best != null) {
            activeHead = best;
            headLookTicks = 18;
            return true;
        }
        return false;
    }

    /** Recursively extracts the first ClickEvent RUN_COMMAND value ("/...") from a chat component and its siblings. */
    private String extractRunCommand(IChatComponent comp) {
        if (comp == null) return null;
        if (comp.getChatStyle() != null) {
            ClickEvent ce = comp.getChatStyle().getChatClickEvent();
            if (ce != null && ce.getAction() == ClickEvent.Action.RUN_COMMAND) {
                String val = ce.getValue();
                if (val != null && val.startsWith("/")) return val;
            }
        }
        List<?> siblings = comp.getSiblings();
        if (siblings != null) {
            for (int i = 0; i < siblings.size(); i++) {
                Object obj = siblings.get(i);
                if (obj instanceof IChatComponent) {
                    String found = extractRunCommand((IChatComponent) obj);
                    if (found != null) return found;
                }
            }
        }
        return null;
    }

    /** True if a non-player chat line reports OUR OWN death or a failed slayer quest on a server that respawns you itself. */
    private boolean isSkyBlockSelfDeath(String msg, boolean isPlayerMsg) {
        if (isPlayerMsg || msg == null) return false;
        String low = msg.toLowerCase().trim();
        int idx = 0;
        while (idx < low.length()) {
            char ch = low.charAt(idx);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) break;
            idx++;
        }
        String cleaned = low.substring(idx);   // strips leading symbols such as the skull before "You died."
        if (cleaned.startsWith("you died") || cleaned.startsWith("you were killed")
                || cleaned.startsWith("you fell into the void")) {
            return true;
        }
        return low.contains("slayer quest failed") && (inFight || bossMode || bossSpawnedOnBoard);
    }

    /** One death handler for vanilla HP <= 0 deaths and for server-side respawn deaths (FakePixel / Hypixel). */
    private void handlePlayerDeath(boolean vanillaDeath, String reason) {
        if (tickCounter - lastDeathHandledTick <= 60) return;   // 3s window: several death messages = one death
        lastDeathHandledTick = tickCounter;
        pendingRestoreTicks = 0;      // a stale hotbar restore must not fire after respawn
        pendingRestoreSlot = -1;
        pendingBatphoneCmd = null;
        pendingBatphoneDelay = 0;
        pendingServerDeath = false;
        pendingDeathReason = "";
        String why = reason == null ? "" : reason;

        boolean wasFight = inFight || bossMode;
        // Only learn from the death if we were NEAR our boss. Dying to a random mob must not rewrite its memory.
        boolean nearBoss = wasFight && (tickCounter - lastNearBossTick <= 60);
        boolean dungeonDeath = dungeonMode;   // learn() may stop the bot, which clears dungeonMode
        // learn(true) runs BEFORE the dodge flags are cleared: postMortem() checks if the fatal hit landed mid-dodge
        if (nearBoss || (wasFight && minibossMode)) {
            float peak = 0F;
            for (float h : hpHist) peak = Math.max(peak, h);
            bigHitSize = Math.max(bigHitSize, Math.min(0.65F, peak / Math.max(1F, mc.thePlayer.getMaxHealth())));
            learn(true);
        } else {
            inFight = false;
            if (!dungeonDeath) {   // farming / random-mob deaths still count toward the safety limits
                sessionDeaths++;
                consecutiveDeaths++;
                checkStop();
            }
        }
        if (dungeonDeath) {
            recordDungeonMistake(true);
            checkStop();
        }
        if (deathScreenshot) {   // a picture beats any guess about the cause
            try {
                ScreenShotHelper.saveScreenshot(mc.mcDataDir, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            } catch (Throwable ignored) { }
        }
        Arrays.fill(hpHist, 0F);
        // Drop the boss lock now so tick() never prints "Boss left without dying"
        laserUntilTick = -1;
        laserGuardianNear = false;
        laserGuardianScanTick = -1000;
        bossSpawnedOnBoard = false;
        activeHead = null;
        headLookTicks = 0;
        headRetryAfter.clear();
        activeBeacon = null;
        beaconTicks = 0;
        beaconStuckTicks = 0;
        escapeTicks = 0;
        panicTicks = 0;
        counterTicks = 0;
        voidgloomHitsPhase = false;
        bossMode = false;
        minibossMode = false;
        cachedBoss = null;
        cachedMiniboss = null;
        inFight = false;
        healDelay = 0;
        aotvAimed = false;
        questGuiTicks = 0;
        if (nearBoss || why.contains("slayer quest failed")) {   // only a death in a boss fight fails the quest
            questActive = false;
            questRequested = false;
            questAttempts = 0;
        }
        if (!vanillaDeath) postDeathCooldownTicks = 60;   // let End Spawn settle: no Batphone spam, no AOTV off the ledge
        release();
        flushRestore();
        say("Death handled (" + (vanillaDeath ? "vanilla" : "server") + ")" + (nearBoss ? ", boss fight lost" : ""));
    }

    /** An attack is expected soon: tank it if your health is high enough, otherwise heal and run. */
    private void predictedAttack(String why) {
        float frac = mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth());
        lastPredictTick = tickCounter;
        if (bigHitSize > 0 && frac >= bigHitSize + tankMargin()) {
            lastTankTick = tickCounter;
            if (tickCounter - lastTankSay > 60) {
                lastTankSay = tickCounter;
                say(why + ": enough health to take it, attacking");
            }
            return;
        }
        escapeTicks = Math.max(escapeTicks, ESCAPE_TICKS + escapeExtra);   // never shorten a longer run (laser phase)
        if (healDelay == 0) heal();
        say(why + ", dodging");
    }

    private void tryEscape(int th, double f) {
        if (lastBossFrac * 100 > th && f * 100 <= th) {
            predictedAttack("Boss at " + th + "%");
        }
    }

    /** Remembers the boss HP step where you just took a big hit (ignores full-HP and Hitshield hits). */
    private void recordBigHit() {
        if (voidgloomHitsPhase || tagFrac < 0) return;
        int b = (int) Math.round(lastBossFrac * 100 / 5.0);
        if (b < 1 || b > 18 || hitSeen[b]) return;
        hitSeen[b] = true;
        hitCounts[b]++;
        if (hitCounts[b] == LEARN_MIN_HITS) say("Learned: boss hits hard near " + (b * 5) + "% HP");
    }

    /** Boss health from 0 to 1: read from the "cur/max" text on its name tags, else from the mob's own health. */
    private double bossFraction(EntityLivingBase boss) {
        scanTags(boss);
        if (tagFrac >= 0) return tagFrac;
        // 20/20 just means "the server never synced a real health value" (true for most mobs on FakePixel/Hypixel)
        if (boss.getMaxHealth() > 20F) return boss.getHealth() / boss.getMaxHealth();
        return -1;
    }

    private double parseNum(String t) {
        if (t == null || t.isEmpty()) return 0;
        t = t.replace(",", "").trim();
        if (t.isEmpty()) return 0;
        double mult = 1;
        char c = Character.toUpperCase(t.charAt(t.length() - 1));
        if (c == 'K') mult = 1e3; else if (c == 'M') mult = 1e6; else if (c == 'B') mult = 1e9;
        if (mult > 1) t = t.substring(0, t.length() - 1);
        return Double.parseDouble(t) * mult;
    }

    /** Roman numeral at the end of a boss/quest name: "Revenant Horror IV" -> 4. Returns -1 if none. */
    private static int romanTier(String name) {
        Matcher m = ROMAN_PATTERN.matcher(name.toUpperCase());
        if (!m.find()) return -1;
        String r = m.group(1);
        if (r.equals("IV")) return 4;
        if (r.equals("V")) return 5;
        if (r.equals("III")) return 3;
        if (r.equals("II")) return 2;
        return 1;
    }

    /** Clicks through the slayer menu: confirm button first, then the matching tier, then the boss. */
    private void handleQuestGui() {
        release();
        questGuiTicks--;
        if (questClickDelay > 0) { questClickDelay--; return; }
        Container c = ((GuiChest) mc.currentScreen).inventorySlots;
        String boss = BOSS_NAMES[type].toLowerCase();
        Slot claim = null, confirm = null, weakConfirm = null, tier = null, bossSlot = null;
        for (Slot sl : c.inventorySlots) {
            if (sl.inventory == mc.thePlayer.inventory || !sl.getHasStack()) continue; // only the menu, never your own items
            String n = StringUtils.stripControlCodes(sl.getStack().getDisplayName()).toLowerCase();
            if (n.contains("slayer quest complete") || n.contains("slayer quest failed")
                    || n.contains("claim reward") || n.contains("click to collect")) {
                if (claim == null) claim = sl;
            } else if (n.startsWith("confirm") || n.contains("start slayer")) {
                if (confirm == null) confirm = sl;
            } else if (n.contains("summon") || n.contains("confirm")) {
                if (weakConfirm == null) weakConfirm = sl;
            } else if (n.contains(boss)) {
                int t = romanTier(n);
                if (t == questTier && tier == null) tier = sl;
                else if (t < 0 && bossSlot == null) bossSlot = sl;
            }
        }
        // Claim completed slayer rewards first; otherwise follow confirm -> tier -> boss -> weakConfirm.
        Slot pick = claim != null ? claim : confirm != null ? confirm : tier != null ? tier : bossSlot != null ? bossSlot : weakConfirm;
        if (pick == null) return;
        mc.playerController.windowClick(c.windowId, pick.slotNumber, 0, 0, mc.thePlayer);
        questClickDelay = 10; // wait for the next menu to open (slow launchers need the extra ticks)
        questGuiTicks = Math.max(questGuiTicks, 160);   // clear failed quest -> boss -> tier -> confirm needs 4 menus
    }

    /** Sends the take-quest command for the remembered type and tier, and arms a retry in case it fails. */
    private void takeQuest() {
        if (++questAttempts > 3) { // a wrong command or message text must not keep spending coins
            autoQuest = false;
            say("Quest command sent 3 times with no 'quest started' message. Auto quest is OFF: check questCommand in settings.properties");
            return;
        }
        String typeName = NAMES[type].toLowerCase();
        if (questCommand.toLowerCase().startsWith("use:")) {
            String quest_item = questCommand.substring(4).trim();            // e.g. a Batphone item in the hotbar
            if (!useItem(quest_item)) {
                say("Quest item '" + quest_item + "' is not in your hotbar: put it in slots 1-9");
            }
        } else {
            String cmd = questCommand;
            if (questCommand.contains("%")) {
                try {
                    cmd = String.format(questCommand, typeName, questTier);
                } catch (RuntimeException ex) {
                    cmd = questCommand;
                }
            }
            mc.thePlayer.sendChatMessage(cmd);
        }
        questGuiTicks = 300;   // 15 seconds in which menu clicking is allowed
        questClickDelay = 10;
        questRequested = true;
        questRetryAt = System.currentTimeMillis() + 15000; // no "quest started" by then: send again
        say("Taking " + NAMES[type] + " tier " + questTier + " quest");
    }

    /** Runs away from the nearest enemy, but never toward an edge. */
    private void retreat() {
        release();
        EntityLivingBase threat = bossMode ? (cachedBoss != null ? cachedBoss : cachedMiniboss) : null;
        if (threat == null) threat = nearestMob(mc.thePlayer, 12.0);
        if (threat == null) return;
        double rx = threat.posX - mc.thePlayer.posX;
        double rz = threat.posZ - mc.thePlayer.posZ;
        float away = (float) Math.toDegrees(Math.atan2(rz, rx)) - 90F + 180F;
        float[] turns = {0F, 40F, -40F, 80F, -80F, 130F, -130F}; // straight away first, then around walls and edges
        // Pass 0: safe ground + no wall; Pass 1: safe ground; Pass 2: no wall (least-bad fallback so we never stand still)
        for (int pass = 0; pass < 3; pass++) {
            for (float turn : turns) {
                float yaw = away + turn;
                boolean ok = (pass == 0) ? (groundAhead(yaw, 1.2, 4) && !isWallAhead(yaw, 1.2))
                        : (pass == 1) ? groundAhead(yaw, 1.2, 4)
                        : !isWallAhead(yaw, 1.2);
                if (ok) {
                    mc.thePlayer.rotationYaw = yaw;
                    press(mc.gameSettings.keyBindForward, true);
                    press(mc.gameSettings.keyBindSprint, true);
                    if (!mc.thePlayer.isSprinting() && !mc.thePlayer.isCollidedHorizontally) {
                        mc.thePlayer.setSprinting(true);
                    }
                    press(mc.gameSettings.keyBindJump, mc.thePlayer.isCollidedHorizontally);
                    return;
                }
            }
        }
        // Absolute last resort: sprint straight away and jump rather than standing frozen
        mc.thePlayer.rotationYaw = away;
        press(mc.gameSettings.keyBindForward, true);
        press(mc.gameSettings.keyBindSprint, true);
        press(mc.gameSettings.keyBindJump, true);
    }

    /** True if there is a solid block within `depth` blocks below the spot `dist` blocks ahead (no void). */
    private boolean groundAhead(double yaw, double dist, int depth) {
        double rad = Math.toRadians(yaw);
        double x = mc.thePlayer.posX - Math.sin(rad) * dist;
        double z = mc.thePlayer.posZ + Math.cos(rad) * dist;
        int by = (int) Math.floor(mc.thePlayer.posY);
        for (int i = 0; i <= depth; i++) {
            BlockPos p = new BlockPos(x, by - i, z);
            if (mc.theWorld.isAirBlock(p)) continue;
            Block b = mc.theWorld.getBlockState(p).getBlock();
            if (b == Blocks.lava || b == Blocks.flowing_lava || b == Blocks.fire || b == Blocks.cactus) return false;
            if (dungeonMode && i == 0 && mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth()) < 0.65F) {
                if (b == Blocks.stone_pressure_plate || b == Blocks.wooden_pressure_plate
                        || b == Blocks.heavy_weighted_pressure_plate || b == Blocks.light_weighted_pressure_plate) {
                    return false; // avoid obvious dungeon floor trap plates when low HP
                }
            }
            return true;
        }
        return false;
    }


    /** True if the player has a clear line of sight (no solid wall) to the target. Cached for 5 ticks per entity. */
    private boolean hasLineOfSight(Entity target) {
        if (mc.theWorld == null || mc.thePlayer == null || target == null) return true;
        int id = target.getEntityId();
        Long cached = losCache.get(id);
        if (cached != null) {
            long packed = cached.longValue();
            if (tickCounter - (packed >>> 1) < 5L) return (packed & 1L) != 0L;
        }
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        AxisAlignedBB bb = target.getEntityBoundingBox();
        if (bb == null) return true;
        double cx = (bb.minX + bb.maxX) * 0.5;
        double cz = (bb.minZ + bb.maxZ) * 0.5;
        double h = Math.max(0.5, bb.maxY - bb.minY);
        Vec3 mid = new Vec3(cx, bb.minY + h * 0.55, cz);
        boolean ok = mc.theWorld.rayTraceBlocks(eyes, mid, false, true, false) == null;
        if (!ok) {
            Vec3 top = new Vec3(cx, bb.minY + h * 0.85, cz);
            ok = mc.theWorld.rayTraceBlocks(eyes, top, false, true, false) == null;
        }
        losCache.put(id, Long.valueOf((tickCounter << 1) | (ok ? 1L : 0L)));
        return ok;
    }

    /** True while the view still points straight at the target: AOTV must never fire along a wall-steered, sideways yaw. */
    private boolean teleportAimOk() {
        return Math.abs(MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw - aimYaw)) <= 12F;
    }

    /** True if a ray along (yaw, pitch) has at least minDist blocks of clear air before hitting any wall. */
    private boolean canTeleportClear(float yaw, float pitch, double minDist) {
        if (mc.theWorld == null || mc.thePlayer == null) return false;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cosPitch = Math.cos(pitchRad);
        double vx = -Math.sin(yawRad) * cosPitch;
        double vy = -Math.sin(pitchRad);
        double vz = Math.cos(yawRad) * cosPitch;
        Vec3 end = eyes.addVector(vx * minDist, vy * minDist, vz * minDist);
        MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(eyes, end, false, true, false);
        return hit == null;
    }

    /** True if a solid wall, fence, low ceiling, or corner blocks walking along yaw at dist. */
    private boolean isWallAhead(double yaw, double dist) {
        double rad = Math.toRadians(yaw);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        double rx = Math.cos(rad);
        double rz = Math.sin(rad);
        int by = (int) Math.floor(mc.thePlayer.posY);
        double nearDist = Math.min(0.75, dist * 0.65);
        // Check close nose point, target distance center, and left/right hitbox shoulders
        if (isBlockedAt(mc.thePlayer.posX + fx * nearDist, by, mc.thePlayer.posZ + fz * nearDist)) return true;
        if (isBlockedAt(mc.thePlayer.posX + fx * dist, by, mc.thePlayer.posZ + fz * dist)) return true;
        double sh = 0.30;
        if (isBlockedAt(mc.thePlayer.posX + fx * dist + rx * sh, by, mc.thePlayer.posZ + fz * dist + rz * sh)) return true;
        return isBlockedAt(mc.thePlayer.posX + fx * dist - rx * sh, by, mc.thePlayer.posZ + fz * dist - rz * sh);
    }

    /** True if a column at (x, by, z) cannot be walked or 1-block-stepped through. */
    private boolean isBlockedAt(double x, int by, double z) {
        BlockPos feet = new BlockPos(x, by, z);
        BlockPos head = new BlockPos(x, by + 1, z);
        if (blocksWalking(head)) return true; // wall or head-height overhang
        if (blocksWalking(feet)) {
            Block b = mc.theWorld.getBlockState(feet).getBlock();
            if (b instanceof BlockFence || b instanceof BlockWall) return true; // 1.5-block tall, unjumpable
            if (blocksWalking(new BlockPos(x, by + 2, z))) return true; // 1-block step blocked by ceiling
        }
        return false;
    }

    private boolean blocksWalking(BlockPos p) {
        if (mc.theWorld.isAirBlock(p)) return false;
        return mc.theWorld.getBlockState(p).getBlock().getMaterial().blocksMovement();
    }

    /** Persistent wall-following steering: commits to the more open side around a wall instead of jittering. */
    private float steerAroundWall(float directYaw) {
        boolean directBlocked = isWallAhead(directYaw, 1.25) || !groundAhead(directYaw, 1.2, 4);
        if (!directBlocked) {
            if (wallAvoidTicks > 0) {
                if (!isWallAhead(directYaw, 2.2)) wallAvoidTicks = 0;
                else wallAvoidTicks--;
            }
            if (wallAvoidTicks == 0) return directYaw;
        }
        if (wallAvoidTicks <= 0) {
            // Pick the side (right +1 or left -1) that has more open space ahead
            int rightScore = 0, leftScore = 0;
            float[] probes = {40F, 75F, 110F};
            for (float a : probes) {
                if (!isWallAhead(directYaw + a, 1.3) && groundAhead(directYaw + a, 1.3, 4)) rightScore++;
                if (!isWallAhead(directYaw + a, 2.5) && groundAhead(directYaw + a, 2.5, 4)) rightScore++;
                if (!isWallAhead(directYaw - a, 1.3) && groundAhead(directYaw - a, 1.3, 4)) leftScore++;
                if (!isWallAhead(directYaw - a, 2.5) && groundAhead(directYaw - a, 2.5, 4)) leftScore++;
            }
            wallAvoidDir = (rightScore >= leftScore) ? 1 : -1;
            wallAvoidTicks = 14;
        } else if (directBlocked) {
            wallAvoidTicks = Math.max(wallAvoidTicks, 8);
        }
        float[] angles = {35F, 60F, 85F, 110F, 135F};
        for (int pass = 0; pass < 2; pass++) {
            int dir = (pass == 0) ? wallAvoidDir : -wallAvoidDir;
            for (float a : angles) {
                float cand = directYaw + a * dir;
                if (!isWallAhead(cand, 1.25) && groundAhead(cand, 1.2, 4)) {
                    wallAvoidDir = dir;
                    return cand;
                }
            }
        }
        return directYaw;
    }

    /** Startup hotbar check: warns once in chat if key combat/healing/travel items are missing. */
    private void checkEquipment() {
        if (mc.thePlayer == null) return;
        List<String> missing = new ArrayList<String>();
        if (findSword() < 0) missing.add("weapon");
        if (findSlot(healItem) < 0 && findSlot(healPotion) < 0) missing.add(healItem);
        if (aotvItem != null && !aotvItem.isEmpty() && findSlot(aotvItem) < 0) missing.add(aotvItem);
        if (!missing.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < missing.size(); i++) sb.append(i > 0 ? ", " : "").append(missing.get(i));
            say("Equipment warning - missing in hotbar: " + sb);
        } else {
            say("Equipment check OK (weapon, heal, travel ready)");
        }
    }

    private void heal() {
        healDelay = healDelayTicks; // about 7 seconds; match your wand's heal duration
        boolean noMana = tickCounter < healNoManaUntil
                || (healFailMana >= 0 && mana >= 0 && mana <= healFailMana && tickCounter - healFailTick < 200);
        if (!noMana && useItem(healItem)) {
            consecutiveHealFails = 0;
            return;
        }
        if ((!noMana || potionDelay == 0) && useItem(healPotion)) {   // backup: splash/potion of healing
            potionDelay = 60;
            consecutiveHealFails = 0;
            if (noMana) healDelay = 40;   // look at the wand again soon, mana comes back
            return;
        }
        consecutiveHealFails++;
        if (consecutiveHealFails >= 3 && tickCounter - lastHealFailAlertTick >= 1200) {
            lastHealFailAlertTick = tickCounter;
            sendWebhook("**Alert** - Repeated heal failures (" + consecutiveHealFails + "x" + (noMana ? ", low mana" : ", item missing") + ")");
        }
        if (noMana) { healDelay = 20; return; }   // nothing to use right now: retry in 1 second, no chat spam
        say("No healing item in hotbar"); healDelay = 200;
        if (tickCounter - lastNoHealAlertTick > 600) {
            lastNoHealAlertTick = tickCounter;
            sendWebhook("**Warning** - No healing item or backup potion found in hotbar!");
        }
    }

    /** Rate-limited webhook alert if mana stays stuck below reserve for over 10s while fighting. */
    private void checkManaRecoveryAlert() {
        if (mana < 0 || maxMana <= 0 || tickCounter - manaSeenTick > 200) {
            lowManaSinceTick = -1;
            return;
        }
        boolean low = mana < maxMana * MANA_RESERVE || (healFailMana >= 0 && mana <= healFailMana && tickCounter - healFailTick < 200);
        if (low && (bossMode || inFight)) {
            if (lowManaSinceTick < 0) lowManaSinceTick = tickCounter;
            if (tickCounter - lowManaSinceTick >= 200 && tickCounter - lastManaAlertTick >= 1200) {
                lastManaAlertTick = tickCounter;
                sendWebhook("**Alert** - Mana not recovering (" + mana + "/" + maxMana + " for 10s+)");
            }
        } else {
            lowManaSinceTick = -1;
        }
    }

    /** Warns once in chat if a configured hotbar item vanishes mid-session, and again only after it returns and vanishes. */
    private void watchHotbar() {
        if (mc.thePlayer == null) return;
        String[] items = {healItem, aotvItem, healPotion, fireWand, iceWand, orbItem};
        String[] labels = {"Heal item", "AOTV", "Heal potion", "Fire wand", "Ice wand", "Power orb"};
        for (int i = 0; i < items.length; i++) {
            if (items[i] == null || items[i].isEmpty()) continue;
            boolean present = findSlot(items[i]) >= 0;
            if (present) {
                hotbarSeen[i] = true;
                hotbarWarned[i] = false;
            } else if (hotbarSeen[i] && !hotbarWarned[i]) {
                hotbarWarned[i] = true;
                say("Hotbar watch: " + labels[i] + " (" + items[i] + ") is no longer in your hotbar!");
            }
        }
    }

    // ---- Session limits, notifications, loot & weapon upkeep ----

    /** Stops the bot when a configured kill/death target is hit (0 = no limit). */
    private void checkStop() {
        if (stopAfterKills > 0 && sessionKills >= stopAfterKills) stopBot("kill target reached (" + stopAfterKills + " bosses)");
        else if (stopAfterDeaths > 0 && sessionDeaths >= stopAfterDeaths) stopBot("death limit reached (" + stopAfterDeaths + ")");
        else if (maxConsecutiveDeaths > 0 && consecutiveDeaths >= maxConsecutiveDeaths) {
            stopBot(consecutiveDeaths + " consecutive deaths (safety pause)");
        }
    }

    private void stopBot(String why) {
        if (!enabled) return;
        enabled = false;
        paused = false;
        dungeonMode = false;
        pendingBatphoneCmd = null;
        pendingBatphoneDelay = 0;
        release();
        flushRestore();
        say("Stopping: " + why);
        sendWebhook("**Stopped** - " + why);
    }

    /** POSTs one line to a Discord-compatible webhook on a background thread so the game never stalls. */
    private void sendWebhook(final String text) {
        if (webhookUrl == null || webhookUrl.isEmpty()) return;
        final String target = webhookUrl;
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(target).openConnection();
                    c.setConnectTimeout(5000);
                    c.setReadTimeout(5000);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json");
                    String json = "{\"content\":\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "").replace("\t", " ") + "\"}";
                    java.io.OutputStream os = c.getOutputStream();
                    os.write(json.getBytes("UTF-8"));
                    os.close();
                    c.getResponseCode();
                    c.disconnect();
                } catch (Exception ignored) { }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private String[] ignoreLootParts = new String[0];
    private String ignoreLootSource = null;

    private boolean isIgnoredLoot(EntityItem item) {
        if (ignoreLoot == null || ignoreLoot.isEmpty() || item == null) return false;
        ItemStack st = item.getEntityItem();
        if (st == null) return false;
        if (!ignoreLoot.equals(ignoreLootSource)) {
            ignoreLootSource = ignoreLoot;
            String[] raw = ignoreLoot.split(",");
            for (int i = 0; i < raw.length; i++) raw[i] = raw[i].trim().toLowerCase();
            ignoreLootParts = raw;
        }
        String low = StringUtils.stripControlCodes(st.getDisplayName()).toLowerCase();
        for (String p : ignoreLootParts) {
            if (!p.isEmpty() && low.contains(p)) return true;
        }
        return false;
    }

    /** Nearest valuable dropped item on the ground (boss loot), skipping configured junk drops. */
    private Entity nearestGroundItem(double range) {
        Entity best = null;
        double bestDist = range;
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (!(en instanceof EntityItem) || en.isDead) continue;
            if (isIgnoredLoot((EntityItem) en)) continue;
            double d = mc.thePlayer.getDistanceToEntity(en);
            if (d < bestDist) { bestDist = d; best = en; }
        }
        return best;
    }



    /** Right-clicks the hotbar item whose name contains the given text. */
    private boolean useItem(String part) {
        int slot = findSlot(part);
        return slot >= 0 && useSlot(slot);
    }

    private boolean useSlot(int slot) {
        if (slot < 0 || slot >= 9) return false;
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
        if (stack == null) return false;
        int previous = mc.thePlayer.inventory.currentItem;
        mc.thePlayer.inventory.currentItem = slot;
        // sendUseItem syncs the held slot to the server before using it
        mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, stack);
        // Do NOT switch back instantly: the held-item-change packet can overtake the use packet and
        // the item fires from the wrong slot. The old slot is restored 2 ticks later instead.
        if (previous != slot && previous >= 0 && previous < 9) {
            if (pendingRestoreTicks == 0) pendingRestoreSlot = previous;
            pendingRestoreTicks = 2;
        }
        String usedName = StringUtils.stripControlCodes(stack.getDisplayName());
        lastUsedItem = usedName.toLowerCase();
        lastUsedTick = tickCounter;
        if (debugItems && !containsIgnoreCase(usedName.toLowerCase(), aotvItem)) { // AOTV fires every half second: no chat spam
            say("Used " + usedName + (mana >= 0 ? " (mana " + mana + ")" : ""));
        }
        return true;
    }

    /** Custom weaponItem first (if set), else any sword, else any axe in the hotbar. */
    private int findSword() {
        if (weaponItem != null && !weaponItem.isEmpty()) {
            int custom = findSlot(weaponItem);
            if (custom >= 0) return custom;
        }
        int held = mc.thePlayer.inventory.currentItem;
        if (isSword(mc.thePlayer.inventory.getStackInSlot(held))) return held;
        for (int i = 0; i < 9; i++) {
            if (isSword(mc.thePlayer.inventory.getStackInSlot(i))) return i;
        }
        // Fallback: an axe is a weapon too, so a swordless hotbar never idles the bot
        if (isAxe(mc.thePlayer.inventory.getStackInSlot(held))) return held;
        for (int i = 0; i < 9; i++) {
            if (isAxe(mc.thePlayer.inventory.getStackInSlot(i))) return i;
        }
        return -1;
    }

    private boolean isAxe(ItemStack s) {
        if (s == null || !(s.getItem() instanceof ItemAxe)) return false;
        String name = StringUtils.stripControlCodes(s.getDisplayName()).toLowerCase();
        return !containsIgnoreCase(name, healItem) && !containsIgnoreCase(name, fireWand)
                && !containsIgnoreCase(name, orbItem) && !containsIgnoreCase(name, aotvItem)
                && !containsIgnoreCase(name, iceWand);
    }

    private boolean isSword(ItemStack s) {
        if (s == null || !(s.getItem() instanceof ItemSword)) return false;
        String name = StringUtils.stripControlCodes(s.getDisplayName()).toLowerCase();
        // Swords that are really your wands or orb don't count as weapons
        return !containsIgnoreCase(name, healItem) && !containsIgnoreCase(name, fireWand)
                && !containsIgnoreCase(name, orbItem) && !containsIgnoreCase(name, aotvItem)
                && !containsIgnoreCase(name, iceWand);
    }

    private static boolean containsIgnoreCase(String lowHaystack, String needle) {
        return needle != null && !needle.isEmpty() && lowHaystack.contains(needle.toLowerCase());
    }

    /** True if the item's description has the marker (like RIGHT CLICK) and no teleport. Cached, tooltips are slow. */
    private boolean hasAbility(ItemStack s, String marker) {
        if (s == null) return false;
        String key = marker + "|" + s.getDisplayName() + "|" + s.getItemDamage();
        Boolean cached = abilityCache.get(key);
        if (cached != null) return cached;
        boolean found = false, teleport = false;
        try {
            List<String> lines = s.getTooltip(mc.thePlayer, false);
            for (String l : lines) {
                String t = StringUtils.stripControlCodes(l).toUpperCase();
                if (t.contains("TELEPORT")) teleport = true;
                if (t.contains(marker)) found = true;
            }
        } catch (Exception ex) {   // a broken tooltip must not feed the error counter every tick
            found = false;
        }
        boolean result = found && !teleport;
        abilityCache.put(key, result);
        return result;
    }

    /** True if you have enough mana left for a wand (unknown mana counts as enough). */
    private boolean manaOk() {
        if (mana < 0 || maxMana <= 0) return true;
        if (tickCounter - manaSeenTick > 200) return true;   // old reading: never block on stale numbers
        float reserve = MANA_RESERVE;
        // The heal is about to come off cooldown in a real boss fight: keep more mana back for it
        if (bossMode && !minibossMode) reserve = healDelay <= 60 ? 0.35F : Math.max(reserve, 0.30F);
        return mana >= maxMana * reserve;
    }

    /** Puts a hotbar restore through right now (used when the bot stops, so no wand stays in your hand). */
    private void flushRestore() {
        if (pendingRestoreTicks > 0 && pendingRestoreSlot >= 0 && pendingRestoreSlot < 9 && mc.thePlayer != null) {
            mc.thePlayer.inventory.currentItem = pendingRestoreSlot;
        }
        pendingRestoreSlot = -1;
        pendingRestoreTicks = 0;
    }

    /** True if the item lore has a RIGHT CLICK marker at all, even a teleport one (Hyperion, Aspect of the End). */
    private boolean hasRightClickText(ItemStack s) {
        if (s == null) return false;
        String key = "ANYRC|" + s.getDisplayName() + "|" + s.getItemDamage();
        Boolean cached = abilityCache.get(key);
        if (cached != null) return cached;
        boolean found = false;
        try {
            List<String> lines = s.getTooltip(mc.thePlayer, false);
            for (String l : lines) {
                if (StringUtils.stripControlCodes(l).toUpperCase().contains(RIGHT_CLICK_TEXT)) { found = true; break; }
            }
        } catch (Exception ex) {
            found = true;   // unknown: be safe and never right-click it
        }
        abilityCache.put(key, found);
        return found;
    }

    private boolean hasSneakArmor() {
        for (ItemStack piece : mc.thePlayer.inventory.armorInventory) {
            if (hasAbility(piece, SNEAK_TEXT)) return true;
        }
        return false;
    }

    private int findSlot(String part) {
        if (part == null || part.isEmpty()) return -1;
        String needle = part.toLowerCase();
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.thePlayer.inventory.getStackInSlot(i);
            if (s != null && StringUtils.stripControlCodes(s.getDisplayName()).toLowerCase().contains(needle)) return i;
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
        press(mc.gameSettings.keyBindBack, false);
        press(mc.gameSettings.keyBindSprint, false);
        sneakTicks = 0;
    }

    // ---- Boss brain ----

    private static double wrap360(double v) {
        v %= 360.0;
        return v < 0 ? v + 360.0 : v;
    }

    private static boolean isEvent(int st) {
        return st >= S_RETREAT && st <= S_TELEPORT;   // moves worth remembering (not plain walking)
    }

    /** Runs every tick of a boss fight: where I stand around the boss, how it moves, what hurt me. */
    private void brainTick(EntityLivingBase boss) {
        EntityLivingBase me = mc.thePlayer;
        double dx = me.posX - boss.posX, dz = me.posZ - boss.posZ;
        double dist = Math.sqrt(dx * dx + dz * dz);

        // 1. My spot: 8 directions measured from where the boss faces, 3 distance bands
        double rel = wrap360(Math.toDegrees(Math.atan2(dz, dx)) - 90.0 - boss.rotationYawHead);
        relAngle = rel;
        int sector = ((int) ((rel + 22.5) / 45.0)) % 8;
        int band = dist < 2.0 ? 0 : dist < 3.2 ? 1 : 2;
        int cell = band * 8 + sector;

        // 2. Damage taken since the last tick belongs to the spot (and boss move) I was in a tick ago
        float hp = me.getHealth();
        double dTick = 0;
        if (lastHp > 0 && hp < lastHp) {
            double d = (lastHp - hp) / Math.max(1F, me.getMaxHealth());
            dTick = d;
            cellDmg[lastCell] += d;
            stateDmg[bState] += d;
            fightCellDmg[lastCell] += d;
            if (escapeTicks > 0 || wasDodging) dodgeDmgTaken += d;
        }
        dmgHist[dmgIdx] = dTick;
        dmgIdx = (dmgIdx + 1) % dmgHist.length;
        lastHp = hp;
        lastCell = cell;
        cellTime[cell] += 1;
        stateTicks[bState] += 1;
        if (tickCounter % 600 == 0) saveLearning();
        if (cellTime[cell] > 40000) { // very long memory: let old data fade a little
            for (int i = 0; i < CELLS; i++) { cellTime[i] *= 0.5; cellDmg[i] *= 0.5; }
        }

        // 3. How the boss moves (positions of the last 4 ticks)
        histN++;
        int cur = (histN - 1) % 4;
        bxHist[cur] = boss.posX;
        bzHist[cur] = boss.posZ;
        double vbx = 0, vbz = 0, step = 0, disp3 = 0;
        if (histN >= 2) {
            int pi = (histN - 2) % 4;
            vbx = boss.posX - bxHist[pi];
            vbz = boss.posZ - bzHist[pi];
            step = Math.sqrt(vbx * vbx + vbz * vbz);
        }
        if (histN >= 4) {
            int oi = (histN - 4) % 4;
            disp3 = Math.hypot(boss.posX - bxHist[oi], boss.posZ - bzHist[oi]);
        }
        double approach = dist > 0.01 ? (vbx * dx + vbz * dz) / dist : 0; // negative = boss walks toward me
        approach = -approach;                                              // now positive = boss walks toward me
        if (disp3 > DASH_MOVE) approach = 0;                               // a dash or teleport says nothing about chasing
        radialAvg = radialAvg * 0.8 + approach * 0.2;
        double vy = boss.posY - bpy;
        bpy = boss.posY;
        airTicks = (!boss.onGround && Math.abs(vy) > 0.12) ? airTicks + 1 : 0;
        stillTicks = step < 0.02 ? stillTicks + 1 : 0;

        int st;
        if (disp3 > TELEPORT_MOVE) st = S_TELEPORT;
        else if (disp3 > DASH_MOVE) st = (bState == S_TELEPORT && stateAge < 8) ? S_TELEPORT : S_DASH;
        else if (airTicks >= 3) st = S_AIR;
        else if (stillTicks >= STILL_TICKS && dist < 12) st = S_STILL;
        else if (radialAvg < -0.06) st = S_RETREAT;
        else if (radialAvg > 0.06) st = S_CHASE;
        else st = S_CIRCLE;

        stateAge++;
        if (st != bState) {
            int fromState = bState;
            trans[fromState * 7 + st]++;
            if (prevState >= 0) {
                int sequenceIndex = (prevState * 7 + fromState) * 7 + st;
                seqTrans[sequenceIndex]++;
            }
            prevState = fromState;
            bState = st;
            stateAge = 0;
            if (isEvent(st)) {
                String nm = st == S_TELEPORT ? "TELEPORT" : "MOVE:" + STATES[st];
                int phase = phaseNow();
                signal(nm);
                signal("P" + phase + ":" + nm);
                if (lastEvent >= 0 && lastEvent != st) { // two moves in a row: "STILL then DASH" is a pattern
                    signal("SEQ:" + STATES[lastEvent] + ">" + STATES[st]);
                    signal("P" + phase + ":SEQ:" + STATES[lastEvent] + ">" + STATES[st]);
                }
                lastEvent = st;
            }
        }
        predictNextMovement();
        watchBoss(boss);
    }

    /** Predicts the next boss movement from the last TWO observed states. */
    private void predictNextMovement() {
        if (voidgloomHitsPhase || prevState < 0 || tickCounter - lastSequencePrediction < 12) return;
        int base = (prevState * 7 + bState) * 7;
        int total = 0, bestState = -1, bestCount = 0;
        for (int nextState = 0; nextState < 7; nextState++) {
            int count = seqTrans[base + nextState];
            total += count;
            if (count > bestCount) { bestCount = count; bestState = nextState; }
        }
        predictedState = bestState;
        // Only trust a sequence after at least 3 observations and 65% agreement.
        // Still/wind-up, dash and teleport are treated as danger signals.
        if (total >= 6 && bestState >= 0 && bestCount * 100 >= total * 75) {
            if (tickCounter - lastSequencePrediction >= 120) {
                lastSequencePrediction = tickCounter;
                signal("OBSERVED:" + STATES[prevState] + ">" + STATES[bState] + ">" + STATES[bestState]);
                // Only pre-dodge if the predicted state is very dangerous AND your HP is below 70%
                double totD = 0, totT = 0;
                for (int i = 0; i < 7; i++) { totD += stateDmg[i]; totT += stateTicks[i]; }
                double avgRate = totT > 0 ? Math.max(totD / totT, 0.0002) : 0.0005;
                float hpFrac = mc.thePlayer.getHealth() / Math.max(1F, mc.thePlayer.getMaxHealth());
                boolean dangerousState = stateTicks[bestState] >= 60 && (stateDmg[bestState] / stateTicks[bestState]) > avgRate * 2.2;
                if (dangerousState && hpFrac < 0.70F && escapeTicks == 0 && panicTicks == 0) {
                    predictedAttack("Predicted dangerous " + STATES[bestState]);
                    if (tickCounter >= laserUntilTick && escapeTicks > 25) escapeTicks = 25;
                }
            }
        }
    }

    private boolean memoryReady() {
        for (double v : cellPenalty) if (v > 0) return true; // a death already taught us where not to stand
        double t = 0;
        for (double v : cellTime) t += v;
        return t >= MIN_MEMORY_TICKS;
    }

    /** Damage per tick in a spot, blended with the overall average so unknown spots count as average. */
    private double cellRate(int c) {
        double d = 0, t = 0;
        for (int i = 0; i < CELLS; i++) { d += cellDmg[i]; t += cellTime[i]; }
        double avg = t > 0 ? Math.max(d / t, 0.0002) : 0.0005;
        return (cellDmg[c] + avg * PRIOR_TIME) / (cellTime[c] + PRIOR_TIME);
    }

    private String zoneName(int c) {
        return SECTORS[c % 8] + (c / 8 == 0 ? " very close" : c / 8 == 1 ? " melee range" : " far");
    }

    /** Picks the spot around the boss where you have taken the least damage (and tries unknown spots now and then). */
    private void updateGoal() {
        if (goalCell >= 0 && --goalTicks > 0) return;
        goalTicks = GOAL_REFRESH;
        int curSector = ((int) ((relAngle + 22.5) / 45.0)) % 8;
        int best = -1;
        double bestScore = Double.MAX_VALUE;
        for (int c = 0; c < 16; c++) { // only the close and melee bands can hit the boss
            int steps = Math.abs(c % 8 - curSector);
            steps = Math.min(steps, 8 - steps);
            double score = cellRate(c) * (cellTime[c] < 100 ? 0.9 : 1.0) * (1.0 + 0.1 * steps) * (1.0 + cellPenalty[c]);
            if (score < bestScore) { bestScore = score; best = c; }
        }
        goalCell = best;
    }

    /** Walks around the boss, the short way, toward the chosen spot. */
    private void steerByMemory() {
        double goalAngle = (goalCell % 8) * 45.0;
        double diff = ((goalAngle - relAngle + 540.0) % 360.0) - 180.0;
        boolean left = diff > 0; // a bigger angle around the boss means walking to your left
        boolean go = Math.abs(diff) > 25.0;
        if (go && !groundAhead(mc.thePlayer.rotationYaw + (left ? -90 : 90), 1.2, 4)) go = false;
        press(mc.gameSettings.keyBindLeft, go && left);
        press(mc.gameSettings.keyBindRight, go && !left);
    }

    private String movementHabits() {
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (int from = 0; from < 7 && shown < 3; from++) {
            int total = 0, top = -1;
            for (int to = 0; to < 7; to++) {
                total += trans[from * 7 + to];
                if (to != from && (top < 0 || trans[from * 7 + to] > trans[from * 7 + top])) top = to;
            }
            if (top < 0 || total < 6 || !(isEvent(from) || isEvent(top))) continue;
            int pct = trans[from * 7 + top] * 100 / total;
            if (pct < 50) continue;
            sb.append(shown == 0 ? "Boss habits: " : ", ").append("after ").append(STATES[from])
                    .append(" it goes ").append(STATES[top]).append(" (").append(pct).append("%)");
            shown++;
        }
        return sb.toString();
    }

    /** Press H: prints what the bot has learned about this boss. */
    private void showStrategy() {
        ensureProfile(false);
        say("Strategy for " + profileKey + ": " + bossKills + " kills, " + deaths + " deaths, "
                + Math.round(totalFightTicks / 20.0) + "s of boss fights remembered");
        int best = -1, worst = -1;
        double bs = Double.MAX_VALUE, ws = -1;
        for (int c = 0; c < 16; c++) {
            if (cellTime[c] < 60) continue;
            double r = cellRate(c);
            if (r < bs) { bs = r; best = c; }
            if (r > ws) { ws = r; worst = c; }
        }
        if (best >= 0 && best != worst) say("Safest place to stand: " + zoneName(best) + ". Most dangerous: " + zoneName(worst));
        else say("Still scouting where it is safe to stand");
        int iv = bestInterval();
        if (iv > 0) say("Big hits come about every " + iv + " seconds");
        StringBuilder spots = new StringBuilder();
        for (int b = 1; b <= 19; b++) if (hitCounts[b] >= LEARN_MIN_HITS) spots.append(b * 5).append("% ");
        if (spots.length() > 0) say("Hits hard near boss HP: " + spots);
        String habits = movementHabits();
        if (habits.length() > 0) say(habits);
        if (predictedState >= 0) say("Sequence model currently expects: " + STATES[predictedState]);
        int learnedSequences = 0;
        for (int v : seqTrans) if (v >= 3) learnedSequences++;
        say("Learned movement sequences: " + learnedSequences);
        double totD = 0, totT = 0;
        for (int i = 0; i < 7; i++) { totD += stateDmg[i]; totT += stateTicks[i]; }
        int pain = -1;
        double pr = 0;
        for (int i = 0; i < 7; i++) {
            if (stateTicks[i] < 40) continue;
            double r = stateDmg[i] / stateTicks[i];
            if (r > pr) { pr = r; pain = i; }
        }
        if (pain >= 0 && totT > 0 && pr > 1.5 * totD / totT) say("Most painful boss move: " + STATES[pain]);
        for (String line : playbook()) say("Plan: " + line);
        int from = Math.max(0, deathLog.size() - 3);
        for (int i = from; i < deathLog.size(); i++) say("Past death: " + deathLog.get(i));
        say(knownSigns() + " attack signs learned, biggest hit " + Math.round(bigHitSize * 100) + "% of your health");
        if (dungeonMode || dungeonRuns > 0 || bestDungeonRunMs > 0L) {
            say("Dungeon: " + dungeonRuns + " runs, " + dungeonDeaths + " deaths"
                    + (bestDungeonRunMs > 0L ? ", best " + (bestDungeonRunMs / 1000L) + "s" : "")
                    + ", " + dungeonDangerSpots.size() + " danger spots remembered");
        }
        say("Limits: kills=" + stopAfterKills + ", deaths=" + stopAfterDeaths
                + ", mins=" + stopAfterMinutes + ", maxStreakDeaths=" + maxConsecutiveDeaths);
    }

    // ---- Death post-mortem: figure out what killed us and rewrite the plan ----

    private int phaseNow() {
        return (int) Math.min(3.0, Math.max(0.0, (1.0 - lastBossFrac) * 4.0)); // which quarter of its health the boss has lost
    }

    private float healLine() {
        return Math.min(0.9F, healBelow + 0.03F * caution + (float) phaseCare[phaseNow()]);
    }

    private float lowLine() {
        return Math.min(0.30F, LOW_HP_STOP + 0.02F * caution);
    }

    private float tankMargin() {
        return TANK_MARGIN + tankExtra + 0.05F * caution;
    }

    /** Looks at the fight you just lost, decides what went wrong, and changes the plan for this boss. */
    private void postMortem() {
        float max = Math.max(1F, mc.thePlayer.getMaxHealth());
        double fin = lastHp > 0 ? lastHp / max : 0;   // the killing blow landed after the last tick we watched
        if (fin > 0) {
            fightCellDmg[lastCell] += fin;
            dmgHist[dmgIdx] = fin;
            dmgIdx = (dmgIdx + 1) % dmgHist.length;
        }
        double d2 = 0;
        for (int i = 1; i <= 40; i++) d2 += dmgHist[((dmgIdx - i) % 60 + 60) % 60]; // damage in the last 2 seconds
        boolean unpredicted = tickCounter - lastPredictTick > 80;
        boolean tankedIt = tickCounter - lastTankTick < 120;
        boolean escaping = escapeTicks > 0 || panicTicks > 0;
        int ph = phaseNow();
        int bossPct = (int) Math.round(Math.max(0.0, lastBossFrac) * 100);
        List<String> notes = new ArrayList<String>();
        // If the last observed boss HP was around the lethal phase, learn to escape earlier next attempt.
        if (tagHp > 0 && tagMaxHp > 0 && d2 >= 0.35) {
            // Learn an absolute-HP warning only when the death followed a genuine burst.
            // A random death must not teach a bogus phase and ruin later attempts.
            double lead = Math.min(Math.max(2000000.0, tagMaxHp * 0.04), tagMaxHp * 0.2);
            double saferTrigger = Math.min(tagMaxHp, tagHp + lead);
            if (learnedBurstHp < 0 || saferTrigger > learnedBurstHp) {
                learnedBurstHp = saferTrigger;
                notes.add("burst warning learned: prepare before " + Math.round(learnedBurstHp / 1000000.0) + "M HP");
            }
        }
        String cause;

        winStreak = 0;
        if (d2 < 0.15) {
            // Anomalous or instant non-combat death (e.g. void/lag): log it without inflating caution
            cause = "sudden non-burst death (no caution penalty)";
            notes.add("kept current plan (insufficient damage evidence)");
        } else if (d2 >= 0.55) {                             // lost over half your health in 2 seconds: a burst
            bigHitSize = Math.max(bigHitSize, (float) Math.min(0.65, d2));
            phaseCare[ph] = Math.min(0.3, phaseCare[ph] + 0.1);
            notes.add("heal earlier when the boss is at " + (100 - ph * 25) + "-" + (75 - ph * 25) + "%");
            if (tankedIt) {
                cause = "tanked a hit that was too big";
                tankExtra = Math.min(0.5F, tankExtra + 0.15F);
                notes.add("only tank hits with much more health");
            } else if (escaping) {
                cause = "ran, but the attack still landed";
                escapeExtra = Math.min(60, escapeExtra + 15);
                dodgeLeadTicks = Math.min(30, dodgeLeadTicks + 5);
                notes.add("dodge earlier & run " + (escapeExtra / 20.0) + "s longer from big attacks");
            } else if (unpredicted) {
                cause = "a burst nothing warned about";
                caution = Math.min(6, caution + 1);
                notes.add("count the signs seen just before it as attack warnings");
            } else {
                cause = "a burst while healing";
                caution = Math.min(6, caution + 1);
            }
        } else if (healDelay > 40 && findSlot(healItem) >= 0) {
            cause = "healing was on cooldown";
            kiteNoHeal = true;
            notes.add("back off while the heal recharges");
        } else {
            cause = "worn down over time";
            caution = Math.min(6, caution + 1);
            notes.add("heal and retreat sooner");
        }

        // Signs seen in the last 3 seconds are now known to come before a deadly hit
        for (Map.Entry<String, Long> en : recentSig.entrySet()) {
            if (tickCounter - en.getValue() <= 60) {
                int[] st = sig.get(en.getKey());
                if (st != null && st[1] < st[0]) st[1]++;
            }
        }
        // Spots that dealt a quarter or more of the damage: avoid them next time, and count that damage double
        double tot = 0;
        for (double v : fightCellDmg) tot += v;
        for (int c = 0; c < CELLS && tot > 0; c++) {
            if (fightCellDmg[c] / tot >= 0.25 && c / 8 < 2) {
                cellPenalty[c] = Math.min(6.0, cellPenalty[c] + 1.5);
                notes.add("stay out of " + zoneName(c));
            }
            cellDmg[c] += fightCellDmg[c];
        }
        deathLog.add("boss at " + bossPct + "%, " + cause);
        while (deathLog.size() > 8) deathLog.remove(0);
        say("Died (" + cause + ") with the boss at " + bossPct + "%" + (tagHp > 0 ? " / " + Math.round(tagHp / 1000000.0) + "M HP" : "") + ". New plan, caution " + caution + ":");
        for (int i = 0; i < notes.size() && i < 4; i++) say(" - " + notes.get(i));
    }

    /** The current plan in plain words (printed after a death and by the K key). */
    private List<String> playbook() {
        List<String> out = new ArrayList<String>();
        out.add("heal at " + Math.round((healBelow + 0.03F * caution) * 100) + "% health, caution level " + caution);
        for (int q = 0; q < 4; q++) {
            if (phaseCare[q] > 0) out.add("extra careful while the boss is at " + (100 - q * 25) + "-" + (75 - q * 25) + "%");
        }
        if (bigHitSize > 0) out.add("tank a big hit only with " + Math.round((bigHitSize + tankMargin()) * 100) + "%+ health");
        if (learnedBurstHp > 0) out.add("escape before dangerous phase at " + Math.round(learnedBurstHp / 1000000.0) + "M boss HP");
        if (escapeExtra > 0) out.add("run " + (escapeExtra / 20.0) + "s longer from big attacks");
        if (kiteNoHeal) out.add("back off while the heal recharges");
        StringBuilder bad = new StringBuilder();
        for (int c = 0; c < CELLS; c++) if (cellPenalty[c] > 0) bad.append(bad.length() > 0 ? ", " : "").append(zoneName(c));
        if (bad.length() > 0) out.add("avoid " + bad);
        return out;
    }

    private boolean evictSign() {
        String worst = null;
        int ws = Integer.MAX_VALUE;
        for (Map.Entry<String, int[]> en : sig.entrySet()) {
            int[] v = en.getValue();
            if (v[1] == 0 && v[0] < ws) { ws = v[0]; worst = en.getKey(); } // forget the least useful sign first
        }
        if (worst == null) return false;
        sig.remove(worst);
        return true;
    }

    private String sessionText() {
        if (sessionStart == 0) return "";
        long ms = System.currentTimeMillis() - sessionStart;
        String out = " | session " + ms / 60000 + "m, " + sessionKills + " kills, " + mobKills + " mobs";
        double hours = ms / 3600000.0;
        if (hours > 0.05 && sessionKills > 0) {
            out += " (" + Math.round(sessionKills / hours) + "/h, avg " + sessionFightTicks / 20 / sessionKills + "s)";
        }
        return out;
    }

    /** Estimated time left on the boss, from how fast its health has been dropping. */
    private String bossEta() {
        long el = tickCounter - fightStart;
        double dropped = 1.0 - lastBossFrac;
        if (el < 100 || dropped < 0.03) return "";
        return " | dead in ~" + Math.round(lastBossFrac / (dropped / el) / 20.0) + "s";
    }

    // ---- Settings: edit .minecraft/config/autoslayer/settings.properties (restart the game after) ----

    private static String opt(Properties pr, String key, String def) {
        if (!pr.containsKey(key)) { pr.setProperty(key, def); return def; }
        String v = pr.getProperty(key);
        return v == null ? "" : v.trim();
    }

    private static int optInt(Properties pr, String key, int def) {
        try { return Integer.parseInt(opt(pr, key, String.valueOf(def))); } catch (NumberFormatException e) { return def; }
    }

    private static double optDouble(Properties pr, String key, double def) {
        try { return Double.parseDouble(opt(pr, key, String.valueOf(def))); } catch (NumberFormatException e) { return def; }
    }

    private void loadSettings() {
        try {
            File f = new File(mc.mcDataDir, "config/autoslayer/settings.properties");
            Properties pr = new Properties();
            if (f.exists()) {
                FileInputStream in = null;
                try {
                    in = new FileInputStream(f);
                    pr.load(in);
                } finally {
                    if (in != null) try { in.close(); } catch (Exception ignored2) { }
                }
            }
            healItem = opt(pr, "healItem", healItem);
            fireWand = opt(pr, "fireWand", fireWand);
            orbItem = opt(pr, "orbItem", orbItem);
            aotvItem = opt(pr, "aotvItem", aotvItem);
            iceWand = opt(pr, "iceWand", iceWand);
            aotvDistance = optDouble(pr, "aotvDistance", aotvDistance);
            aotvCooldown = optInt(pr, "aotvCooldownTicks", aotvCooldown);
            iceCooldown = optInt(pr, "iceCooldownTicks", iceCooldown);
            wandCooldown = optInt(pr, "wandCooldownTicks", wandCooldown);
            orbCooldown = optInt(pr, "orbCooldownTicks", orbCooldown);
            joinCommand = opt(pr, "joinCommand", joinCommand);
            dungeonText = opt(pr, "dungeonText", dungeonText);
            runEndText = opt(pr, "runEndText", runEndText);
            minibossNames = opt(pr, "minibossNames", minibossNames);
            autoQuest = Boolean.parseBoolean(opt(pr, "autoQuest", String.valueOf(autoQuest)));
            questCommand = opt(pr, "questCommand", questCommand);
            autoRespawn = Boolean.parseBoolean(opt(pr, "autoRespawn", String.valueOf(autoRespawn)));
            showHud = Boolean.parseBoolean(opt(pr, "showHud", String.valueOf(showHud)));
            debugItems = Boolean.parseBoolean(opt(pr, "debugItems", String.valueOf(debugItems)));
            pickBeacons = Boolean.parseBoolean(opt(pr, "pickBeacons", String.valueOf(pickBeacons)));
            dungeonAutoReady = Boolean.parseBoolean(opt(pr, "dungeonAutoReady", String.valueOf(dungeonAutoReady)));
            dungeonPickKeys = Boolean.parseBoolean(opt(pr, "dungeonPickKeys", String.valueOf(dungeonPickKeys)));
            dungeonAutoFreeChest = Boolean.parseBoolean(opt(pr, "dungeonAutoFreeChest", String.valueOf(dungeonAutoFreeChest)));
            dungeonAutoStart = Boolean.parseBoolean(opt(pr, "dungeonAutoStart", String.valueOf(dungeonAutoStart)));
            healDelayTicks = optInt(pr, "healDelayTicks", healDelayTicks);
            healPotion = opt(pr, "healPotion", healPotion);
            stopAfterKills = optInt(pr, "stopAfterKills", 0);
            stopAfterDeaths = optInt(pr, "stopAfterDeaths", 0);
            stopAfterMinutes = optInt(pr, "stopAfterMinutes", 0);
            webhookUrl = opt(pr, "webhookUrl", "");
            deathScreenshot = Boolean.parseBoolean(opt(pr, "deathScreenshot", "false"));
            weaponItem = opt(pr, "weaponItem", weaponItem);
            ignoreLoot = opt(pr, "ignoreLoot", ignoreLoot);
            maxConsecutiveDeaths = optInt(pr, "maxConsecutiveDeaths", maxConsecutiveDeaths);
            safetyPauseOnChat = Boolean.parseBoolean(opt(pr, "safetyPauseOnChat", String.valueOf(safetyPauseOnChat)));
            questTier = Math.max(1, Math.min(5, optInt(pr, "questTier", questTier)));
            autoSell = Boolean.parseBoolean(opt(pr, "autoSell", String.valueOf(autoSell)));
            sellCommand = opt(pr, "sellCommand", sellCommand);
            sellFreeSlots = Math.max(0, optInt(pr, "sellFreeSlots", sellFreeSlots));
            sellProtect = opt(pr, "sellProtect", sellProtect);
            syncTypeFromScoreboard = Boolean.parseBoolean(opt(pr, "syncTypeFromScoreboard", String.valueOf(syncTypeFromScoreboard)));
            lookAtHeads = Boolean.parseBoolean(opt(pr, "lookAtHeads", String.valueOf(lookAtHeads)));
            int legacyLaser = pr.containsKey("laserRetreatTicks") ? optInt(pr, "laserRetreatTicks", 165) : 165;
            // 150 was the old default and ended before the 8s beam phase did: upgrade it
            if (legacyLaser == 150) legacyLaser = 165;
            if ("150".equals(pr.getProperty("laser66Ticks"))) pr.setProperty("laser66Ticks", "165");
            if ("150".equals(pr.getProperty("laser33Ticks"))) pr.setProperty("laser33Ticks", "165");
            laser66Ticks = Math.max(60, optInt(pr, "laser66Ticks", legacyLaser));
            laser33Ticks = Math.max(60, optInt(pr, "laser33Ticks", legacyLaser));
            skipWalledMobs = Boolean.parseBoolean(opt(pr, "skipWalledMobs", String.valueOf(skipWalledMobs)));
            swordCooldown = Math.max(20, optInt(pr, "swordCooldownTicks", swordCooldown));
            f.getParentFile().mkdirs();
            File tmp = new File(f.getPath() + ".tmp");
            FileOutputStream out = null;
            try {
                out = new FileOutputStream(tmp);
                pr.store(out, "AutoSlayer settings. /as reload works live, no restart.");
            } finally {
                if (out != null) try { out.close(); } catch (Exception ignored2) { }
            }
            if (f.exists()) f.delete();
            tmp.renameTo(f);
        } catch (Exception ignored) { }
    }


    private boolean fightLooksWon() {
        if (dungeonMode || questCompleteSeen) return true;
        EntityLivingBase b = lastSeenBoss;
        if (b == null) return true;
        if (b.worldObj != mc.theWorld) return false;
        return b.getHealth() <= 0 || lastBossFrac <= 0.08;
    }

    private void saveState() {
        try {
            Properties pr = new Properties();
            pr.setProperty("type", String.valueOf(type));
            pr.setProperty("questTier", String.valueOf(questTier));
            pr.setProperty("floor", String.valueOf(floorIdx));
            File f = new File(mc.mcDataDir, "config/autoslayer/state.properties");
            f.getParentFile().mkdirs();
            File tmp = new File(f.getPath() + ".tmp");
            FileOutputStream out = null;
            try {
                out = new FileOutputStream(tmp);
                pr.store(out, "AutoSlayer remembered choices");
            } finally {
                if (out != null) try { out.close(); } catch (Exception ignored2) { }
            }
            if (f.exists()) f.delete();
            tmp.renameTo(f);
        } catch (Exception ignored) { }
    }

    private void loadState() {
        try {
            File f = new File(mc.mcDataDir, "config/autoslayer/state.properties");
            if (!f.exists()) return;
            Properties pr = new Properties();
            FileInputStream in = null;
            try {
                in = new FileInputStream(f);
                pr.load(in);
            } finally {
                if (in != null) try { in.close(); } catch (Exception ignored2) { }
            }
            int t = Integer.parseInt(pr.getProperty("type", "0"));
            if (t >= 0 && t < MOBS.length) type = t;
            int q = Integer.parseInt(pr.getProperty("questTier", String.valueOf(questTier)));
            if (q >= 1 && q <= 5) questTier = q;
            int fl = Integer.parseInt(pr.getProperty("floor", "0"));
            if (fl >= 0 && fl < FLOORS.length) floorIdx = fl;
        } catch (Exception ignored) { }
    }

    private void startSession() {
        sessionStart = System.currentTimeMillis();
        sessionKills = 0;
        sessionDeaths = 0;
        sessionFightTicks = 0;
        consecutiveHealFails = 0;
        lowManaSinceTick = -1;
        Arrays.fill(hotbarSeen, false);
        Arrays.fill(hotbarWarned, false);
        watchHotbar();
    }

    private boolean sellDue() {
        if (!autoSell || bossSpawnedOnBoard || sellGuiTicks > 0 || mc.currentScreen != null || System.currentTimeMillis() < sellRetryAt) return false;
        int free = 0;
        for (int i = 0; i < 36; i++) if (mc.thePlayer.inventory.getStackInSlot(i) == null) free++;
        return free <= sellFreeSlots;
    }

    private void startSell() {
        sellCount = 0;
        sellOpened = false;
        sellTries.clear();
        lastSellSlot = -1;
        sellGuiTicks = 100;
        sellClickDelay = 6;
        sellRetryAt = System.currentTimeMillis() + 30000;
        say("Inventory full: opening the sell menu (" + sellCommand + ")");
        if (sellCommand.toLowerCase().startsWith("use:")) useItem(sellCommand.substring(4).trim());
        else mc.thePlayer.sendChatMessage(sellCommand);
    }

    private void endSellWaiting() {
        sellGuiTicks = 0;
        if (sellOpened) return;
        if (++sellFails >= 2) {
            autoSell = false;
            say("Auto sell OFF: the sell menu never opened (Booster Cookie active? check sellCommand)");
        } else {
            say("The sell menu did not open, will try again later");
        }
        sellRetryAt = System.currentTimeMillis() + 60000;
    }

    private void handleSellGui() {
        release();
        if (!sellOpened) { sellOpened = true; sellGuiTicks = 400; sellClickDelay = 6; }
        if (--sellGuiTicks <= 0) { finishSell(); return; }
        Container c = ((GuiChest) mc.currentScreen).inventorySlots;
        if (mc.thePlayer.inventory.getItemStack() != null) {
            if (lastSellSlot >= 0) mc.playerController.windowClick(c.windowId, lastSellSlot, 0, 0, mc.thePlayer);
            autoSell = false;
            sellGuiTicks = 0;
            closeChestGui();
            say("Auto sell OFF: this menu picks items up instead of selling them");
            return;
        }
        if (sellClickDelay > 0) { sellClickDelay--; return; }
        for (Slot sl : c.inventorySlots) {
            if (sl.inventory != mc.thePlayer.inventory || !sl.getHasStack()) continue;
            int idx = sl.getSlotIndex();
            if (idx < 9 || idx > 35) continue;
            Integer tried = sellTries.get(sl.slotNumber);
            if (tried != null && tried >= 2) continue;
            if (isProtectedFromSale(sl.getStack())) continue;
            sellTries.put(sl.slotNumber, tried == null ? 1 : tried + 1);
            lastSellSlot = sl.slotNumber;
            mc.playerController.windowClick(c.windowId, sl.slotNumber, 0, 0, mc.thePlayer);
            sellCount++;
            sellClickDelay = 2;
            return;
        }
        finishSell();
    }

    private void finishSell() {
        sellGuiTicks = 0;
        closeChestGui();
        sellTotal += sellCount;
        sellFails = 0;
        say("Auto sell: clicked " + sellCount + " stacks (total " + sellTotal + ")");
        sellRetryAt = System.currentTimeMillis() + (sellCount > 0 ? 20000 : 300000);
        sendWebhook("**Auto sell** - " + sellCount + " stacks");
    }

    private boolean isProtectedFromSale(ItemStack s) {
        String n = StringUtils.stripControlCodes(s.getDisplayName()).toLowerCase();
        if (n.startsWith("[lv")) return true;
        if (containsIgnoreCase(n, healItem) || containsIgnoreCase(n, fireWand) || containsIgnoreCase(n, orbItem)
                || containsIgnoreCase(n, aotvItem) || containsIgnoreCase(n, iceWand) || containsIgnoreCase(n, healPotion)
                || containsIgnoreCase(n, weaponItem)) return true;
        if (!sellProtect.equals(sellProtectSource)) {
            sellProtectSource = sellProtect;
            String[] raw = sellProtect.split(",");
            for (int i = 0; i < raw.length; i++) raw[i] = raw[i].trim().toLowerCase();
            sellProtectParts = raw;
        }
        for (String part : sellProtectParts) {
            if (!part.isEmpty() && n.contains(part)) return true;
        }
        return false;
    }

    private List<String> scoreboardLines() {
        List<String> out = new ArrayList<String>();
        if (mc.theWorld == null) return out;
        Scoreboard sb = mc.theWorld.getScoreboard();
        if (sb == null) return out;
        ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
        if (obj == null) return out;
        out.add(StringUtils.stripControlCodes(obj.getDisplayName()));
        List<Score> list = new ArrayList<Score>(sb.getSortedScores(obj));
        for (int i = list.size() - 1; i >= 0; i--) {
            String pn = list.get(i).getPlayerName();
            if (pn == null || pn.startsWith("#")) continue;
            ScorePlayerTeam team = sb.getPlayersTeam(pn);
            out.add(StringUtils.stripControlCodes(ScorePlayerTeam.formatPlayerName(team, pn)));
        }
        return out;
    }

    private void syncQuestFromScoreboard() {
        List<String> lines = scoreboardLines();
        int at = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).toLowerCase().contains("slayer quest")) { at = i; break; }
        }
        if (at < 0) {
            bossSpawnedOnBoard = false;
            if (lines.size() >= 4) questBoardMisses++;
            if (questBoardMisses >= 3 && questSeenOnBoard && questActive && !questRequested) {
                questActive = false;
                say("The scoreboard shows no slayer quest: taking a new one");
            }
            return;
        }
        questBoardMisses = 0;
        questSeenOnBoard = true;
        boolean slainOrFailed = false;
        boolean slayBoss = false;
        for (int j = at + 1; j < lines.size() && j <= at + 3; j++) {
            String low = lines.get(j).toLowerCase();
            if (low.contains("boss slain") || low.contains("quest failed")) slainOrFailed = true;
            if (low.contains("slay the boss")) slayBoss = true;
            for (int b = 0; b < BOSS_NAMES.length; b++) {
                if (!low.contains(BOSS_NAMES[b].toLowerCase())) continue;
                int t = romanTier(lines.get(j));
                if (t > 0) questTier = t;
                if (b != type && syncTypeFromScoreboard) {
                    type = b;
                    inFight = false;
                    bossMode = false;
                    cachedBoss = null;
                    cachedMiniboss = null;
                    activeBeacon = null;
                    release();
                    say("Scoreboard quest is " + BOSS_NAMES[b] + ": slayer type switched to " + NAMES[b]);
                    saveState();
                }
                break;
            }
        }
        bossSpawnedOnBoard = slayBoss && !slainOrFailed;
        if (slainOrFailed) {
            if (questActive && !questRequested) questActive = false;
        } else if (!questActive) {
            questActive = true;
            questRequested = false;
            questAttempts = 0;
        }
    }

    /** Press G: writes scoreboard, action bar, recent chat, and nearby named entities to config/autoslayer/dump.txt. */
    private void dumpWorld() {
        try {
            File f = new File(mc.mcDataDir, "config/autoslayer/dump.txt");
            f.getParentFile().mkdirs();
            FileWriter w = null;
            try {
                w = new FileWriter(f, false);
                w.write("=== AutoSlayer Dump ===\n");
                w.write("ActionBar: " + lastActionBar + "\n\n--- Scoreboard ---\n");
                if (mc.theWorld != null && mc.theWorld.getScoreboard() != null) {
                    Scoreboard sb = mc.theWorld.getScoreboard();
                    ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
                    if (obj != null) {
                        for (Score sc : sb.getSortedScores(obj)) {
                            ScorePlayerTeam team = sb.getPlayersTeam(sc.getPlayerName());
                            w.write(StringUtils.stripControlCodes(ScorePlayerTeam.formatPlayerName(team, sc.getPlayerName())) + "\n");
                        }
                    }
                }
                w.write("\n--- Nearby Named Entities (24b) ---\n");
                if (mc.theWorld != null && mc.thePlayer != null) {
                    for (Entity en : mc.theWorld.loadedEntityList) {
                        if (en.isDead || mc.thePlayer.getDistanceToEntity(en) > 24.0) continue;
                        if (!(en instanceof EntityArmorStand) && !en.hasCustomName()) continue;
                        String n = StringUtils.stripControlCodes(en.getDisplayName().getUnformattedText());
                        w.write(en.getClass().getSimpleName() + " [" + Math.round(mc.thePlayer.getDistanceToEntity(en)) + "b]: " + n + "\n");
                    }
                }
                w.write("\n--- Recent Chat ---\n");
                for (String c : chatLog) w.write(c + "\n");
            } finally {
                if (w != null) try { w.close(); } catch (Exception ignored2) { }
            }
            say("Dumped game text to config/autoslayer/dump.txt");
        } catch (Exception ex) {
            say("Dump failed: " + ex.getMessage());
        }
    }

    /** Prints one compact status line for /as status. */
    private void showStatus() {
        String qState = dungeonMode ? ("Dungeon " + FLOORS[floorIdx])
                : ((questActive ? "Active" : questRequested ? "Requesting" : "Idle") + " T" + questTier + " " + NAMES[type]);
        String lock = (bossMode && cachedBoss != null) ? ("LOCKED (" + Math.round(lastBossFrac * 100) + "% HP)")
                : (bossMode && minibossMode ? "MINI-BOSS" : "none");
        String healStr = healDelay == 0 ? "READY" : (((healDelay + 19) / 20) + "s");
        String manaStr = (mana >= 0 && maxMana > 0) ? (mana + "/" + maxMana) : "n/a";
        double hours = sessionStart > 0 ? Math.max(0.01, (System.currentTimeMillis() - sessionStart) / 3600000.0) : 0.0;
        long kph = (sessionStart > 0 && sessionKills > 0) ? Math.round(sessionKills / hours) : 0L;
        say("Status" + (paused ? " [PAUSED]" : enabled ? " [ON]" : " [OFF]")
                + " | Quest: " + qState + " | Boss: " + lock
                + " | Heal: " + healStr + " | Mana: " + manaStr
                + " | Kills: " + sessionKills + " (" + kph + "/h)");
    }

    /** In-game client command: /as <stats|status|reload|help|set> [key] [value] */
    private class AutoSlayerCommand extends CommandBase {
        public String getCommandName() { return "as"; }
        public String getCommandUsage(ICommandSender sender) { return "/as <stats|status|reload|help|set> [key] [value]"; }
        public int getRequiredPermissionLevel() { return 0; }
        public boolean canCommandSenderUseCommand(ICommandSender sender) { return true; }

        public void processCommand(ICommandSender sender, String[] args) {
            if (args.length == 0 || args[0].equalsIgnoreCase("stats")) {
                showStrategy();
                return;
            }
            if (args[0].equalsIgnoreCase("status")) {
                showStatus();
                return;
            }
            if (args[0].equalsIgnoreCase("reload")) {
                int keepTier = questTier;
                loadSettings();
                questTier = keepTier;
                say("Reloaded settings.properties live (quest tier kept at " + keepTier + ")");
                return;
            }
            if (args[0].equalsIgnoreCase("help")) {
                say("Commands: /as stats | /as status | /as reload | /as help | /as set <key> <value>");
                say("Combat/Heal: healbelow, healitem, healpotion, healdelayticks, weaponitem, firewand, icewand, orbitem, aotvitem");
                say("Cooldowns/Move: aotvdistance, aotvcooldownticks, icecooldownticks, swordcooldownticks, wandcooldownticks, orbcooldownticks, laser66ticks, laser33ticks, pickbeacons, lookatheads, skipwalledmobs");
                say("Quest/Sell/Safety: autoquest, questcommand, questtier, synctypefromscoreboard, minibossnames, autosell, sellcommand, sellfreeslots, sellprotect, ignoreloot, safetypauseonchat, autorespawn, showhud, debugitems, deathscreenshot, webhookurl");
                say("Limits/Dungeon: stopafterkills, stopafterdeaths, stopafterminutes, maxconsecutivedeaths, joincommand, dungeontext, runendtext, dungeonautoready, dungeonautostart, dungeonpickkeys, dungeonautofreechest");
                return;
            }
            if (args[0].equalsIgnoreCase("set") && args.length >= 2) {
                String k = args[1].toLowerCase();
                StringBuilder vb = new StringBuilder();
                for (int i = 2; i < args.length; i++) vb.append(i > 2 ? " " : "").append(args[i]);
                String v = vb.toString();
                try {
                    if (k.equals("healbelow")) healBelow = Math.max(0.1F, Math.min(0.95F, Float.parseFloat(v)));
                    else if (k.equals("healitem")) healItem = v;
                    else if (k.equals("healpotion")) healPotion = v;
                    else if (k.equals("healdelayticks")) healDelayTicks = Math.max(20, Integer.parseInt(v));
                    else if (k.equals("weaponitem")) weaponItem = v;
                    else if (k.equals("firewand")) fireWand = v;
                    else if (k.equals("icewand")) iceWand = v;
                    else if (k.equals("orbitem")) orbItem = v;
                    else if (k.equals("aotvitem")) aotvItem = v;
                    else if (k.equals("aotvdistance")) aotvDistance = Math.max(2.0, Double.parseDouble(v));
                    else if (k.equals("aotvcooldownticks")) aotvCooldown = Math.max(1, Integer.parseInt(v));
                    else if (k.equals("icecooldownticks")) iceCooldown = Math.max(10, Integer.parseInt(v));
                    else if (k.equals("swordcooldownticks")) swordCooldown = Math.max(20, Integer.parseInt(v));
                    else if (k.equals("wandcooldownticks")) wandCooldown = Math.max(10, Integer.parseInt(v));
                    else if (k.equals("orbcooldownticks")) orbCooldown = Math.max(20, Integer.parseInt(v));
                    else if (k.equals("laser66ticks")) laser66Ticks = Math.max(60, Integer.parseInt(v));
                    else if (k.equals("laser33ticks")) laser33Ticks = Math.max(60, Integer.parseInt(v));
                    else if (k.equals("pickbeacons")) pickBeacons = Boolean.parseBoolean(v);
                    else if (k.equals("lookatheads")) lookAtHeads = Boolean.parseBoolean(v);
                    else if (k.equals("skipwalledmobs")) skipWalledMobs = Boolean.parseBoolean(v);
                    else if (k.equals("autoquest")) { autoQuest = Boolean.parseBoolean(v); questAttempts = 0; questRequested = false; }
                    else if (k.equals("questcommand")) { questCommand = v; questAttempts = 0; }
                    else if (k.equals("questtier")) { questTier = Math.max(1, Math.min(5, Integer.parseInt(v))); saveState(); }
                    else if (k.equals("synctypefromscoreboard")) syncTypeFromScoreboard = Boolean.parseBoolean(v);
                    else if (k.equals("minibossnames")) minibossNames = v;
                    else if (k.equals("autosell")) autoSell = Boolean.parseBoolean(v);
                    else if (k.equals("sellcommand")) sellCommand = v;
                    else if (k.equals("sellfreeslots")) sellFreeSlots = Math.max(0, Integer.parseInt(v));
                    else if (k.equals("sellprotect")) sellProtect = v;
                    else if (k.equals("ignoreloot")) ignoreLoot = v;
                    else if (k.equals("safetypauseonchat")) safetyPauseOnChat = Boolean.parseBoolean(v);
                    else if (k.equals("autorespawn")) autoRespawn = Boolean.parseBoolean(v);
                    else if (k.equals("showhud")) showHud = Boolean.parseBoolean(v);
                    else if (k.equals("debugitems")) debugItems = Boolean.parseBoolean(v);
                    else if (k.equals("deathscreenshot")) deathScreenshot = Boolean.parseBoolean(v);
                    else if (k.equals("webhookurl")) webhookUrl = v;
                    else if (k.equals("stopafterkills")) stopAfterKills = Math.max(0, Integer.parseInt(v));
                    else if (k.equals("stopafterdeaths")) stopAfterDeaths = Math.max(0, Integer.parseInt(v));
                    else if (k.equals("stopafterminutes")) stopAfterMinutes = Math.max(0, Integer.parseInt(v));
                    else if (k.equals("maxconsecutivedeaths")) maxConsecutiveDeaths = Math.max(0, Integer.parseInt(v));
                    else if (k.equals("joincommand")) joinCommand = v;
                    else if (k.equals("dungeontext")) dungeonText = v;
                    else if (k.equals("runendtext")) runEndText = v;
                    else if (k.equals("dungeonautoready")) dungeonAutoReady = Boolean.parseBoolean(v);
                    else if (k.equals("dungeonautostart")) dungeonAutoStart = Boolean.parseBoolean(v);
                    else if (k.equals("dungeonpickkeys")) dungeonPickKeys = Boolean.parseBoolean(v);
                    else if (k.equals("dungeonautofreechest")) dungeonAutoFreeChest = Boolean.parseBoolean(v);
                    else { say("Unknown key: " + args[1] + " (run /as help)"); return; }
                } catch (NumberFormatException ex) {
                    say("Invalid number for " + args[1] + ": " + v);
                    return;
                }
                say("Set " + args[1] + " = " + v + " (this session; put it in settings.properties to keep it)");
                return;
            }
            say("Usage: /as stats | /as status | /as reload | /as help | /as set <key> <value>");
        }
    }

    private void say(String msg) {
        if (mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new ChatComponentText("[AutoSlayer] " + msg));
        }
    }
}
