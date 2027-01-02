package com.ironmancoach;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.ScriptID;
import net.runelite.api.Skill;
import net.runelite.api.StructComposition;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.gameval.DBTableID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Notification;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.NpcLootReceived;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemEquipmentStats;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStats;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.plugins.banktags.tabs.Layout;
import net.runelite.client.plugins.banktags.tabs.LayoutManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.ImageUtil;

@PluginDescriptor(
	name = "Ironman Coach",
	description = "Tells ironmen which item, quest or skill to go for next",
	tags = {"ironman", "progression", "goals", "gear", "skills"}
)
@PluginDependency(BankTagsPlugin.class)
public class IronmanCoachPlugin extends Plugin
{
	private static final String TIME_TRACKING = "timetracking";
	/** Slayer target that stands for a boss task. */
	private static final int BOSS_TARGET = 98;
	private static final String KEY_BANK = "bank";
	private static final String KEY_HIDDEN = "hidden";
	private static final String KEY_PINNED = "pinned";
	private static final String KEY_PINS = "gearPins";
	private static final String KEY_PACE = "pace.";
	private static final String KEY_GEAR = "gear";
	private static final String KEY_WEEK = "week";
	private static final String KEY_POTIONS = "potions";
	private static final String KEY_GROUP = "groupStorage";
	private static final String FEAST = "RECIPE_FOR_DISASTER";
	private static final String KEY_GROUP_GEAR = "groupGear";
	private static final String KEY_STORE = "store";
	private static final String GROUP_STORAGE = "in your group storage";
	private static final String BANK_TAG = "_ironmancoach_";
	/** The game's lists of Combat Achievements, from easy to grandmaster, and the names of the monsters. */
	private static final int[] ACHIEVEMENTS = {3981, 3982, 3983, 3984, 3985, 3986};
	private static final int ACHIEVEMENT_MONSTERS = 3971;
	private static final int ACHIEVEMENT_ID = 1306;
	private static final int ACHIEVEMENT_NAME = 1308;
	private static final int ACHIEVEMENT_DESCRIPTION = 1309;
	private static final int ACHIEVEMENT_MONSTER = 1312;
	/** From easy up; 2 means that the rewards are unlocked. */
	private static final int[] ACHIEVEMENT_TIERS = {VarbitID.CA_TIER_STATUS_EASY, VarbitID.CA_TIER_STATUS_MEDIUM, VarbitID.CA_TIER_STATUS_HARD,
		VarbitID.CA_TIER_STATUS_ELITE, VarbitID.CA_TIER_STATUS_MASTER, VarbitID.CA_TIER_STATUS_GRANDMASTER};
	private static final int[] ACHIEVEMENT_THRESHOLDS = {VarbitID.CA_THRESHOLD_EASY, VarbitID.CA_THRESHOLD_MEDIUM, VarbitID.CA_THRESHOLD_HARD,
		VarbitID.CA_THRESHOLD_ELITE, VarbitID.CA_THRESHOLD_MASTER, VarbitID.CA_THRESHOLD_GRANDMASTER};
	/** Each of these holds 32 achievements. */
	private static final int[] ACHIEVED = {
		VarPlayerID.CA_TASK_COMPLETED_0, VarPlayerID.CA_TASK_COMPLETED_1, VarPlayerID.CA_TASK_COMPLETED_2,
		VarPlayerID.CA_TASK_COMPLETED_3, VarPlayerID.CA_TASK_COMPLETED_4, VarPlayerID.CA_TASK_COMPLETED_5,
		VarPlayerID.CA_TASK_COMPLETED_6, VarPlayerID.CA_TASK_COMPLETED_7, VarPlayerID.CA_TASK_COMPLETED_8,
		VarPlayerID.CA_TASK_COMPLETED_9, VarPlayerID.CA_TASK_COMPLETED_10, VarPlayerID.CA_TASK_COMPLETED_11,
		VarPlayerID.CA_TASK_COMPLETED_12, VarPlayerID.CA_TASK_COMPLETED_13, VarPlayerID.CA_TASK_COMPLETED_14,
		VarPlayerID.CA_TASK_COMPLETED_15, VarPlayerID.CA_TASK_COMPLETED_16, VarPlayerID.CA_TASK_COMPLETED_17,
		VarPlayerID.CA_TASK_COMPLETED_18, VarPlayerID.CA_TASK_COMPLETED_19, VarPlayerID.CA_TASK_COMPLETED_20
	};
	private static final int[] POUCH_RUNES = {VarbitID.RUNE_POUCH_TYPE_1, VarbitID.RUNE_POUCH_TYPE_2, VarbitID.RUNE_POUCH_TYPE_3,
		VarbitID.RUNE_POUCH_TYPE_4, VarbitID.RUNE_POUCH_TYPE_5, VarbitID.RUNE_POUCH_TYPE_6};
	private static final int[] POUCH_AMOUNTS = {VarbitID.RUNE_POUCH_QUANTITY_1, VarbitID.RUNE_POUCH_QUANTITY_2, VarbitID.RUNE_POUCH_QUANTITY_3,
		VarbitID.RUNE_POUCH_QUANTITY_4, VarbitID.RUNE_POUCH_QUANTITY_5, VarbitID.RUNE_POUCH_QUANTITY_6};
	private static final int[] BOLT_POUCH_TYPES = {VarbitID.XBOWS_POUCH_SLOT1, VarbitID.XBOWS_POUCH_SLOT2, VarbitID.XBOWS_POUCH_SLOT3, VarbitID.XBOWS_POUCH_SLOT4};
	private static final int[] BOLT_POUCH_AMOUNTS = {VarbitID.XBOWS_POUCH_NUM1, VarbitID.XBOWS_POUCH_NUM2, VarbitID.XBOWS_POUCH_NUM3, VarbitID.XBOWS_POUCH_NUM4};
	/** Planks by the varbit that counts them in the plank sack. */
	private static final Map<Integer, Integer> PLANK_SACK = Map.of(VarbitID.PLANK_SACK_PLAIN, ItemID.WOODPLANK, VarbitID.PLANK_SACK_OAK, ItemID.PLANK_OAK,
		VarbitID.PLANK_SACK_TEAK, ItemID.PLANK_TEAK, VarbitID.PLANK_SACK_MAHOGANY, ItemID.PLANK_MAHOGANY);
	/** Every watering can the tool leprechauns can have, by the number the game uses for it. */
	private static final int[] WATERING_CANS = {-1, ItemID.WATERING_CAN_0, ItemID.WATERING_CAN_1, ItemID.WATERING_CAN_2, ItemID.WATERING_CAN_3, ItemID.WATERING_CAN_4,
		ItemID.WATERING_CAN_5, ItemID.WATERING_CAN_6, ItemID.WATERING_CAN_7, ItemID.WATERING_CAN_8, ItemID.ZEAH_WATERINGCAN};
	/** Some stores are sent with this added to their number, because they are not the player's own inventory. */
	private static final int OTHER_CONTAINER = 0x8000;
	/** Where the Chat Commands plugin keeps kill counts. */
	private static final String KILL_COUNT = "killcount";
	private static final String SHORTEST_PATH = "shortestpath";
	private static final String SHORTEST_PATH_NAME = "Shortest Path";
	/** Ticks between checks; quests and run times are read every tenth check. */
	/** Ticks between two times that the advice is worked out, and the same after something that changes a lot, such as a quest or a level. */
	private static final int REFRESH_TICKS = 10;
	private static final int SOON_TICKS = 2;
	private static final int MINUTE_TICKS = 100;
	/** Quests to look at in one tick, which gives all of them in a few seconds without a hitch. */
	private static final int QUESTS_PER_TICK = 20;
	/** Ticks to look at every quest after the quest points changed, because the quest itself can follow a little later. */
	private static final int AFTER_QUEST_TICKS = 3;
	/** Varbits that do not mean done yet when they are 1: the Knight Waves, three diaries where that means started, and Fairytale II, where the fairy rings work from 40. */
	private static final Map<Integer, Integer> DONE_FROM = Map.of(VarbitID.KR_KNIGHTWAVES_STATE, 8, VarbitID.ATJUN_EASY_DONE, 2,
		VarbitID.ATJUN_MED_DONE, 2, VarbitID.ATJUN_HARD_DONE, 2, VarbitID.FAIRY2_QUEENCURE_QUEST, 40);
	/** For every boat the player can have: whether he has it, and what kind it is. */
	private static final int[][] BOATS = {{VarbitID.SAILING_BOAT_1_OWNED, VarbitID.SAILING_BOAT_1_TYPE}, {VarbitID.SAILING_BOAT_2_OWNED, VarbitID.SAILING_BOAT_2_TYPE},
		{VarbitID.SAILING_BOAT_3_OWNED, VarbitID.SAILING_BOAT_3_TYPE}, {VarbitID.SAILING_BOAT_4_OWNED, VarbitID.SAILING_BOAT_4_TYPE},
		{VarbitID.SAILING_BOAT_5_OWNED, VarbitID.SAILING_BOAT_5_TYPE}};

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private SkillIconManager skillIconManager;

	@Inject
	private Gson gson;

	@Inject
	private Notifier notifier;

	@Inject
	private EventBus eventBus;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private WorldMapPointManager worldMapPointManager;

	@Inject
	private BankTagsService bankTags;

	@Inject
	private TagManager tagManager;

	@Inject
	private LayoutManager layoutManager;

	@Inject
	private IronmanCoachConfig config;

	private CoachData data;
	private Advisor advisor;
	private CoachPanel panel;
	private NavigationButton navButton;

	/** Item ids the goals ask about; nothing else is remembered. */
	private final Set<Integer> relevantItems = new HashSet<>();
	private final Set<Quest> relevantQuests = new HashSet<>();
	private final Set<Integer> relevantVarbits = new HashSet<>();
	/** Those that count the tasks of the diaries. */
	private final Set<Integer> diaryVarbits = new HashSet<>();

	private Map<Integer, Integer> bankItems;
	/** Doses in the potion storage, by the id of the potion with one dose. */
	private Map<Integer, Integer> storedPotions = new HashMap<>();
	private boolean potionsChanged;
	/** What was in the shared storage of a group ironman the last time it was open. */
	private Map<Integer, Integer> groupItems = new HashMap<>();
	private Set<Integer> groupGear = new HashSet<>();
	/** What was in the costume room, the tackle box and the like the last time they were open, by the name of the store. */
	private final Map<String, Map<Integer, Integer>> stores = new HashMap<>();
	/** Everything seen in there since the last refresh, because an item can be taken out quickly. */
	private final Set<Integer> seenInGroup = new HashSet<>();
	private boolean groupChanged;
	private final List<Achievement> achievements = new ArrayList<>();
	/** What the player is preparing for, or null. */
	private Trip trip;
	private List<String> lastForgotten = List.of();
	/** Ids of everything in the bank that can be worn. */
	private Set<Integer> bankGear = new HashSet<>();
	/** Bonuses per item id; an empty value means it cannot be worn. */
	private final Map<Integer, Optional<Equip>> equipment = new HashMap<>();
	/** Levels needed to wear an item, by item id. */
	private final Map<Integer, Map<String, Integer>> wearLevels = new HashMap<>();
	private Week week;
	/** Whether the bank has been opened since logging in. */
	private boolean bankOpened;
	/** Keys of the goals of the player, in his own order. */
	private final List<String> goals = new ArrayList<>();
	private final Map<String, Pace> paces = new HashMap<>();
	private final Map<Skill, XpPace> xpPaces = new EnumMap<>(Skill.class);
	private WorldMapPoint mapPoint;
	private BufferedImage icon;
	private Hidden hidden = new Hidden();
	private Pins pins = new Pins();
	private final Set<String> finishedQuests = new HashSet<>();
	private final Set<String> startedQuests = new HashSet<>();
	/** Runs that were still growing at the last check, so a notification comes only once. */
	private final Set<String> growing = new HashSet<>();
	private boolean profileLoaded;
	/** True when something changed since the last refresh, and when that should not wait. */
	private boolean dirty;
	private boolean urgent;
	private int ticks;
	private int lastRefresh;
	/** Ticks left to look at every quest, and where the usual round is. */
	private int allQuests;
	private Iterator<Quest> questRound = Collections.emptyIterator();
	private final Map<Skill, Integer> levels = new EnumMap<>(Skill.class);

	@Provides
	IronmanCoachConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(IronmanCoachConfig.class);
	}

	@Override
	protected void startUp() throws Exception
	{
		data = read("data.json", CoachData.class);
		data.quests = read("quests.json", CoachData.QuestList.class);
		// A quest can be newer than the player's version of RuneLite.
		final Set<String> known = Arrays.stream(Quest.values()).map(Quest::name).collect(Collectors.toSet());
		data.quests.keySet().retainAll(known);
		loadLevels();
		collectRelevant();

		advisor = new Advisor(data);
		panel = new CoachPanel(data, advisor, itemManager, skillIconManager, new CoachPanel.Actions()
		{
			@Override
			public void hide(Suggestion suggestion)
			{
				clientThread.invoke(() -> IronmanCoachPlugin.this.hide(suggestion));
			}

			@Override
			public void unhide(String key)
			{
				clientThread.invoke(() -> IronmanCoachPlugin.this.unhide(key));
			}

			@Override
			public void unhideAll()
			{
				clientThread.invoke(IronmanCoachPlugin.this::unhideAll);
			}

			@Override
			public void pin(String key)
			{
				clientThread.invoke(() -> IronmanCoachPlugin.this.pin(key));
			}

			@Override
			public void first(String key)
			{
				clientThread.invoke(() -> IronmanCoachPlugin.this.putFirst(key));
			}

			@Override
			public void change(Consumer<Pins> change)
			{
				clientThread.invoke(() -> IronmanCoachPlugin.this.change(change));
			}

			@Override
			public void showOnMap(Suggestion suggestion)
			{
				clientThread.invoke(() -> IronmanCoachPlugin.this.showOnMap(suggestion));
			}

			@Override
			public void prepare(Trip trip)
			{
				clientThread.invoke(() -> IronmanCoachPlugin.this.prepare(trip));
			}
		});

		icon = ImageUtil.loadImageResource(IronmanCoachPlugin.class, "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Ironman Coach")
			.icon(icon)
			.priority(6)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		tagManager.registerTag(BANK_TAG, this::isForTrip);
		showMarked();
		resetSession();
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(navButton);
		clientThread.invoke(() -> prepare(null));
		tagManager.unregisterTag(BANK_TAG);
		achievements.clear();
		clearMap();
		icon = null;
		navButton = null;
		panel = null;
		advisor = null;
		data = null;
		relevantItems.clear();
		relevantQuests.clear();
		relevantVarbits.clear();
		diaryVarbits.clear();
		equipment.clear();
		wearLevels.clear();
		resetSession();
	}

	private <T> T read(String file, Class<T> type) throws IOException
	{
		try (InputStream in = IronmanCoachPlugin.class.getResourceAsStream(file);
			Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
		{
			return gson.fromJson(reader, type);
		}
	}

	/** The file groups item ids by the levels they need, written as "ATTACK:75 STRENGTH:75". */
	private void loadLevels() throws IOException
	{
		final CoachData.WearLevels groups = read("wear.json", CoachData.WearLevels.class);
		groups.forEach((levels, ids) ->
		{
			final Map<String, Integer> needs = new LinkedHashMap<>();
			for (String level : levels.split(" "))
			{
				final String[] parts = level.split(":");
				needs.put(parts[0], Integer.valueOf(parts[1]));
			}
			for (String id : ids.split(","))
			{
				wearLevels.put(Integer.valueOf(id), needs);
			}
		});
	}

	private void addQuests(List<String> quests)
	{
		if (quests != null)
		{
			quests.forEach(quest -> relevantQuests.add(Quest.valueOf(quest)));
		}
	}

	private void collectRelevant()
	{
		for (CoachData.Source source : data.sources)
		{
			addQuests(source.quests);
			if (source.adviceGear != null)
			{
				source.adviceGear.forEach(gear -> relevantItems.addAll(gear.items));
			}
			if (source.currency != null && source.currency.item > 0)
			{
				relevantItems.add(source.currency.item);
			}
			if (source.unlock != null)
			{
				relevantItems.addAll(source.unlock.items);
				relevantVarbits.add(source.unlock.varbit);
			}
			if (source.target != null)
			{
				relevantVarbits.add(source.target.rigourVarbit);
				relevantVarbits.add(source.target.auguryVarbit);
				if (source.target.mustWear != null && source.target.mustWear.unlessVarbit != 0)
				{
					relevantVarbits.add(source.target.mustWear.unlessVarbit);
				}
			}
		}
		for (CoachData.Goal goal : data.goals)
		{
			if (goal.parts != null)
			{
				goal.parts.forEach(part -> relevantItems.addAll(part.items));
			}
			if (goal.steps != null)
			{
				goal.steps.forEach(step -> relevantItems.addAll(step.items));
			}
			if (goal.varbits != null)
			{
				relevantVarbits.addAll(goal.varbits);
			}
			if (goal.better > 0)
			{
				relevantVarbits.add(goal.better);
			}
			if (goal.bought > 0)
			{
				relevantVarbits.add(goal.bought);
			}
			if (goal.proof > 0)
			{
				relevantVarbits.add(goal.proof);
			}
			if (goal.diary != null)
			{
				relevantVarbits.add(goal.diary.complete);
				if (goal.diary.each == null)
				{
					diaryVarbits.add(goal.diary.count);
				}
				else
				{
					diaryVarbits.addAll(goal.diary.each.keySet());
				}
			}
			addQuests(goal.quests);
			addQuests(goal.started);
		}
		data.supplies.values().forEach(kinds -> kinds.forEach(item -> relevantItems.addAll(item.ids)));
		data.stores.stream().filter(store -> store.items != null).forEach(store -> relevantItems.addAll(store.items));
		data.quests.forEach((quest, info) ->
		{
			relevantQuests.add(Quest.valueOf(quest));
			if (info.make != null)
			{
				info.make.forEach(item -> relevantItems.addAll(item.items));
			}
		});
		for (CoachData.Master master : data.masters)
		{
			if (master.eliteVarbit > 0)
			{
				relevantVarbits.add(master.eliteVarbit);
			}
		}
		data.wearDiaries.forEach(diary -> relevantVarbits.add(diary.varbit));
		for (int[] boat : BOATS)
		{
			relevantVarbits.add(boat[0]);
			relevantVarbits.add(boat[1]);
		}
		relevantItems.add(Advisor.COINS);
		relevantQuests.add(Quest.DESERT_TREASURE_I);
		relevantQuests.add(Quest.A_KINGDOM_DIVIDED);
		for (CoachData.SkillPlan plan : data.skills)
		{
			for (CoachData.Method method : plan.methods)
			{
				if (method.quest != null)
				{
					relevantQuests.add(Quest.valueOf(method.quest));
				}
				if (method.quests != null)
				{
					method.quests.forEach(quest -> relevantQuests.add(Quest.valueOf(quest)));
				}
				if (method.materials != null)
				{
					method.materials.forEach(this::addMaterial);
				}
				if (method.tool != null)
				{
					relevantItems.addAll(method.tool);
				}
			}
			if (plan.halfMade != null)
			{
				plan.halfMade.forEach(half ->
				{
					relevantItems.addAll(half.items);
					half.materials.forEach(this::addMaterial);
					if (half.quest != null)
					{
						relevantQuests.add(Quest.valueOf(half.quest));
					}
				});
			}
		}
	}

	private void addMaterial(CoachData.Material material)
	{
		relevantItems.addAll(material.items);
		if (material.from != null)
		{
			material.from.forEach(part -> relevantItems.addAll(part.items));
		}
	}

	private void resetSession()
	{
		bankItems = null;
		storedPotions = new HashMap<>();
		potionsChanged = false;
		groupItems = new HashMap<>();
		groupGear = new HashSet<>();
		stores.clear();
		seenInGroup.clear();
		groupChanged = false;
		trip = null;
		lastForgotten = List.of();
		bankGear = new HashSet<>();
		week = null;
		bankOpened = false;
		hidden = new Hidden();
		pins = new Pins();
		finishedQuests.clear();
		startedQuests.clear();
		growing.clear();
		paces.clear();
		xpPaces.clear();
		goals.clear();
		profileLoaded = false;
		dirty = false;
		urgent = false;
		ticks = 0;
		lastRefresh = 0;
		allQuests = AFTER_QUEST_TICKS;
		questRound = Collections.emptyIterator();
		levels.clear();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			resetSession();
			final CoachPanel target = panel;
			SwingUtilities.invokeLater(() -> target.showState(null));
		}
		else if (event.getGameState() != GameState.LOGGED_IN && event.getGameState() != GameState.LOADING)
		{
			// The totals are sent again after logging in or changing worlds.
			xpPaces.values().forEach(XpPace::pause);
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		dirty = true;
		final Integer before = levels.put(event.getSkill(), event.getLevel());
		urgent |= before != null && before != event.getLevel();
		xpPaces.computeIfAbsent(event.getSkill(), skill -> new XpPace()).update(event.getXp(), Instant.now().getEpochSecond());
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (event.getVarpId() == VarPlayerID.QP)
		{
			allQuests = AFTER_QUEST_TICKS;
		}
		if (event.getVarpId() == VarPlayerID.SLAYER_TARGET || relevantVarbits.contains(event.getVarbitId()) || diaryVarbits.contains(event.getVarbitId()))
		{
			dirty = true;
			urgent = true;
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.BANK)
		{
			bankItems = relevantIn(event.getItemContainer());
			bankGear = wearableIn(event.getItemContainer());
			bankOpened = true;
			if (profileLoaded)
			{
				saveBank();
			}
			potionsChanged = true;
			dirty = true;
		}
		else if (event.getContainerId() == InventoryID.INV_GROUP_TEMP)
		{
			groupChanged = true;
		}
		else if (event.getContainerId() == InventoryID.INV || event.getContainerId() == InventoryID.WORN)
		{
			// Something may have gone in or out of the potion storage.
			potionsChanged = true;
			dirty = true;
		}
		else
		{
			data.stores.stream().filter(store -> store.container == (event.getContainerId() & ~OTHER_CONTAINER))
				.filter(store -> store.accounts == null || store.accounts.contains(account())).findFirst()
				.ifPresent(store -> readStore(store, event.getItemContainer()));
		}
	}

	private void readStore(CoachData.Store store, ItemContainer container)
	{
		final Map<Integer, Integer> found = relevantIn(container);
		wearableIn(container).forEach(id -> found.putIfAbsent(id, 1));
		stores.put(store.name, found);
		if (profileLoaded)
		{
			save(KEY_STORE + store.container, quantities(found));
		}
		dirty = true;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (!profileLoaded)
		{
			if (configManager.getRSProfileKey() == null)
			{
				return;
			}
			loadProfile();
		}

		readQuests();
		if (ticks % MINUTE_TICKS == 0)
		{
			// The run timers go on, whatever the player does.
			dirty = true;
		}
		if (potionsChanged && client.getWidget(InterfaceID.Bankmain.UNIVERSE) != null)
		{
			potionsChanged = false;
			readStoredPotions();
		}
		// Only while it is open: what comes in when it closes says nothing about the contents.
		if (groupChanged && client.getWidget(InterfaceID.SharedBank.ITEMS) != null)
		{
			groupChanged = false;
			readGroupStorage();
		}
		if (dirty && (ticks == 0 || ticks - lastRefresh >= (urgent ? SOON_TICKS : REFRESH_TICKS)))
		{
			refresh();
		}
		ticks++;
	}

	private void readGroupStorage()
	{
		final ItemContainer container = client.getItemContainer(InventoryID.INV_GROUP_TEMP);
		if (container == null)
		{
			return;
		}
		groupItems = relevantIn(container);
		groupGear = wearableIn(container);
		seenInGroup.addAll(groupItems.keySet());
		save(KEY_GROUP, quantities(groupItems));
		save(KEY_GROUP_GEAR, groupGear);
		dirty = true;
	}

	private void loadProfile()
	{
		profileLoaded = true;
		hidden = Hidden.parse(load(KEY_HIDDEN));
		pins = Pins.parse(configManager.getRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_PINS));
		if (bankItems != null)
		{
			saveBank();
		}
		else if (configManager.getRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_BANK) != null)
		{
			bankItems = new HashMap<>();
			loadQuantities(KEY_BANK, bankItems);
		}
		if (bankGear.isEmpty())
		{
			load(KEY_GEAR).forEach(id -> bankGear.add(Integer.valueOf(id)));
		}
		if (storedPotions.isEmpty())
		{
			loadQuantities(KEY_POTIONS, storedPotions);
		}
		if (groupItems.isEmpty())
		{
			loadQuantities(KEY_GROUP, groupItems);
			load(KEY_GROUP_GEAR).forEach(id -> groupGear.add(Integer.valueOf(id)));
		}
		for (CoachData.Store store : data.stores)
		{
			// An empty one was opened as well.
			if ((store.accounts == null || store.accounts.contains(account())) && !stores.containsKey(store.name)
				&& configManager.getRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_STORE + store.container) != null)
			{
				final Map<Integer, Integer> items = new HashMap<>();
				loadQuantities(KEY_STORE + store.container, items);
				stores.put(store.name, items);
			}
		}
		week = Week.parse(configManager.getRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_WEEK));
		goals.clear();
		// Something that is no longer in the list could not be taken away.
		load(KEY_PINNED).stream().filter(key -> advisor.name(key) != null).limit(PlayerState.MOST_GOALS).forEach(goals::add);
		for (CoachData.Source source : data.sources)
		{
			paces.put(source.id, Pace.parse(configManager.getRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_PACE + source.id)));
		}
	}

	private List<String> load(String key)
	{
		final String value = configManager.getRSProfileConfiguration(IronmanCoachConfig.GROUP, key);
		return value == null || value.isEmpty() ? List.of() : Arrays.asList(value.split(","));
	}

	private void save(String key, Collection<?> values)
	{
		configManager.setRSProfileConfiguration(IronmanCoachConfig.GROUP, key,
			values.stream().map(String::valueOf).sorted().collect(Collectors.joining(",")));
	}

	private void saveBank()
	{
		save(KEY_GEAR, bankGear);
		save(KEY_BANK, quantities(bankItems));
	}

	/** As "id:quantity", to save them. */
	private static List<String> quantities(Map<Integer, Integer> items)
	{
		return items.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.toList());
	}

	private void loadQuantities(String key, Map<Integer, Integer> items)
	{
		for (String saved : load(key))
		{
			// The first version saved only the ids of the bank.
			final String[] parts = saved.split(":");
			items.put(Integer.valueOf(parts[0]), parts.length > 1 ? Integer.parseInt(parts[1]) : 1);
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (IronmanCoachConfig.GROUP.equals(event.getGroup()) && "food".equals(event.getKey()))
		{
			dirty = true;
			urgent = true;
		}
		// Chat Commands writes the new kill count here after every kill.
		if (KILL_COUNT.equals(event.getGroup()) && event.getNewValue() != null)
		{
			for (CoachData.Source source : data.sources)
			{
				if (source.kc != null && isKillCountOf(source, event.getKey()))
				{
					completed(source);
				}
			}
		}
	}

	@Subscribe
	public void onNpcLootReceived(NpcLootReceived event)
	{
		final String name = event.getNpc().getName();
		for (CoachData.Source source : data.sources)
		{
			if (source.npc != null && source.npc.equalsIgnoreCase(name))
			{
				completed(source);
			}
		}
	}

	private static boolean isKillCountOf(CoachData.Source source, String key)
	{
		// Raids add their mode to the name, and some bosses are written with "the".
		return key.startsWith(source.kc) || key.startsWith("the " + source.kc);
	}

	private int killCount(String boss)
	{
		final Integer kills = configManager.getRSProfileConfiguration(KILL_COUNT, boss, int.class);
		return kills == null ? 0 : kills;
	}

	private void completed(CoachData.Source source)
	{
		final Pace pace = paces.get(source.id);
		if (pace != null && pace.complete(Instant.now().getEpochSecond(), source.perHour))
		{
			configManager.setRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_PACE + source.id, pace.save());
			dirty = true;
		}
	}

	/** Looks at every quest after one is done, and otherwise at some of them each tick, for those that are started and for miniquests. */
	private void readQuests()
	{
		if (allQuests > 0)
		{
			allQuests--;
			relevantQuests.forEach(this::readQuest);
			return;
		}
		for (int i = 0; i < QUESTS_PER_TICK; i++)
		{
			if (!questRound.hasNext())
			{
				questRound = relevantQuests.iterator();
			}
			readQuest(questRound.next());
		}
	}

	private void readQuest(Quest quest)
	{
		if (finishedQuests.contains(quest.name()))
		{
			return;
		}
		final QuestState progress = quest.getState(client);
		if (progress == QuestState.FINISHED ? finishedQuests.add(quest.name()) : progress == QuestState.IN_PROGRESS && startedQuests.add(quest.name()))
		{
			dirty = true;
			urgent = true;
		}
		if (progress == QuestState.FINISHED)
		{
			startedQuests.remove(quest.name());
		}
	}

	private Account account()
	{
		return Account.of(client.getVarbitValue(VarbitID.IRONMAN));
	}

	private Map<Integer, Integer> relevantIn(ItemContainer container)
	{
		final Map<Integer, Integer> found = new HashMap<>();
		if (container != null)
		{
			// Only the bank never has notes in it.
			final boolean notes = container.getId() != InventoryID.BANK;
			for (Item item : container.getItems())
			{
				final int id = notes ? unnoted(item.getId()) : item.getId();
				if (item.getQuantity() > 0 && relevantItems.contains(id))
				{
					found.merge(id, item.getQuantity(), Integer::sum);
				}
			}
		}
		return found;
	}

	/** The item itself for a noted one, because those count as well. */
	private int unnoted(int id)
	{
		if (id <= 0)
		{
			return id;
		}
		final ItemComposition item = itemManager.getItemComposition(id);
		return item.getNote() == -1 ? id : item.getLinkedNoteId();
	}

	private Set<Integer> wearableIn(ItemContainer container)
	{
		final Set<Integer> found = new HashSet<>();
		if (container != null)
		{
			for (Item item : container.getItems())
			{
				// A few arrows or darts are not enough to go anywhere with.
				if (item.getQuantity() > 0 && equip(item.getId()).isPresent()
					&& (item.getQuantity() >= Equip.HANDFUL || !itemManager.getItemComposition(item.getId()).isStackable()))
				{
					found.add(item.getId());
				}
			}
		}
		return found;
	}

	private Optional<Equip> equip(int id)
	{
		return id <= 0 ? Optional.empty() : equipment.computeIfAbsent(id, this::readEquip);
	}

	private Optional<Equip> readEquip(int id)
	{
		final ItemStats stats = itemManager.getItemStats(id);
		if (stats == null || !stats.isEquipable() || stats.getEquipment() == null)
		{
			return Optional.empty();
		}
		final ItemEquipmentStats bonuses = stats.getEquipment();
		final Equip equip = new Equip();
		equip.id = id;
		equip.name = itemManager.getItemComposition(id).getName();
		equip.key = Equip.plain(equip.name);
		equip.slot = bonuses.getSlot();
		equip.needs = wearLevels.getOrDefault(id, Collections.emptyMap());
		equip.diary = data.wearDiaries.stream().filter(diary -> equip.key.matches(diary.match)).findFirst().orElse(null);
		data.wearQuests.forEach((quest, pattern) ->
		{
			if (equip.key.matches(pattern))
			{
				equip.quest = quest;
				equip.questName = data.quests.get(quest).name;
			}
		});
		equip.price = itemManager.getItemPrice(id);
		equip.twoHanded = bonuses.isTwoHanded();
		equip.weight = stats.getWeight();
		equip.stab = bonuses.getAstab();
		equip.slash = bonuses.getAslash();
		equip.crush = bonuses.getAcrush();
		equip.magic = bonuses.getAmagic();
		equip.ranged = bonuses.getArange();
		equip.strength = bonuses.getStr();
		equip.rangedStrength = bonuses.getRstr();
		equip.magicDamage = bonuses.getMdmg();
		equip.prayer = bonuses.getPrayer();
		equip.speed = bonuses.getAspeed();
		equip.defences = Map.of("stab", bonuses.getDstab(), "slash", bonuses.getDslash(), "crush", bonuses.getDcrush(), "magic", bonuses.getDmagic(), "ranged", bonuses.getDrange());
		equip.defence = equip.defences.values().stream().mapToInt(bonus -> bonus).sum();
		return Optional.of(equip);
	}

	private void readGear(PlayerState state)
	{
		// What is on comes first, because of two items that are just as good the first one is kept.
		state.worn.addAll(wearableIn(client.getItemContainer(InventoryID.WORN)));
		final Set<Integer> ids = new LinkedHashSet<>(state.worn);
		ids.addAll(bankGear);
		ids.addAll(wearableIn(client.getItemContainer(InventoryID.INV)));
		if (quiverAmount() > 0)
		{
			ids.add(client.getVarpValue(VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO));
		}
		ids.addAll(boltPouch());
		// What is in the bank as well is easier to get there.
		state.kept.keySet().removeAll(ids);
		groupGear.stream().filter(ids::add).forEach(id -> state.kept.put(id, GROUP_STORAGE));
		stores.values().forEach(items -> ids.addAll(items.keySet()));
		ids.forEach(id -> equip(id).ifPresent(state.gear::add));
		for (CoachData.Goal goal : data.goals)
		{
			if (goal.parts != null && !Advisor.isDone(goal, state))
			{
				equip(goal.icon).ifPresent(item -> state.goalGear.put(goal.id, item));
			}
		}
		data.extras.forEach(extra -> equip(extra.icon).ifPresent(item -> state.extraGear.put(extra.id, item)));
	}

	/** Keeps the account as it was on Monday, so the panel can show what changed since. */
	private void readWeek(PlayerState state)
	{
		final LocalDate today = LocalDate.now();
		boolean changed = false;
		if (week == null || !Week.mondayOf(today).equals(week.monday))
		{
			week = Week.start(today, state);
			changed = true;
		}
		if (week.check(state, data.goals) || changed)
		{
			configManager.setRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_WEEK, week.save());
		}
		state.week = week;
	}

	private static void addItems(PlayerState state, Map<Integer, Integer> found)
	{
		found.forEach((id, quantity) -> state.items.merge(id, quantity, Integer::sum));
	}

	/** Adds what is in another store, and remembers the place of everything that is only there. */
	private static void addStored(PlayerState state, Map<Integer, Integer> found, String place)
	{
		found.keySet().stream().filter(id -> !state.items.containsKey(id)).forEach(id -> state.kept.put(id, place));
		state.stored.addAll(found.keySet());
		addItems(state, found);
	}

	/** What the tool leprechauns look after. The game always tells this, so there is no need to visit one. */
	private Map<Integer, Integer> leprechaun()
	{
		final Map<Integer, Integer> tools = new HashMap<>();
		if (client.getVarbitValue(VarbitID.FARMING_TOOLS_FAIRYSECATEURS) == 1
			&& client.getVarbitValue(VarbitID.FARMING_TOOLS_SECATEURS) + client.getVarbitValue(VarbitID.FARMING_TOOLS_EXTRASECATEURS) > 0)
		{
			tools.put(ItemID.FAIRY_ENCHANTED_SECATEURS, 1);
		}
		if (client.getVarbitValue(VarbitID.FARMING_TOOLS_SPADE) + client.getVarbitValue(VarbitID.FARMING_TOOLS_EXTRASPADES) > 0)
		{
			tools.put(ItemID.SPADE, 1);
		}
		if (client.getVarbitValue(VarbitID.FARMING_TOOLS_DIBBER) + client.getVarbitValue(VarbitID.FARMING_TOOLS_EXTRADIBBERS) > 0)
		{
			tools.put(ItemID.DIBBER, 1);
		}
		final int can = client.getVarbitValue(VarbitID.FARMING_TOOLS_WATERINGCAN);
		if (can > 0 && can < WATERING_CANS.length)
		{
			tools.put(WATERING_CANS[can], 1);
		}
		// 1 is an empty one, and more tells what is in it.
		final int bucket = client.getVarbitValue(VarbitID.FARMING_TOOLS_BOTTOMLESS_BUCKET_TYPE);
		if (bucket > 0)
		{
			tools.put(bucket == 1 ? ItemID.BOTTOMLESS_COMPOST_BUCKET : ItemID.BOTTOMLESS_COMPOST_BUCKET_FILLED, 1);
		}
		return tools;
	}

	/** The kinds of bolts in the bolt pouch, when there are enough of them. */
	private Set<Integer> boltPouch()
	{
		final Set<Integer> bolts = new HashSet<>();
		for (int i = 0; i < BOLT_POUCH_TYPES.length; i++)
		{
			final int type = client.getVarbitValue(BOLT_POUCH_TYPES[i]);
			if (type > 0 && type < data.boltPouch.size() && client.getVarbitValue(BOLT_POUCH_AMOUNTS[i]) >= Equip.HANDFUL)
			{
				bolts.add(data.boltPouch.get(type));
			}
		}
		return bolts;
	}

	private void refresh()
	{
		dirty = false;
		urgent = false;
		lastRefresh = ticks;

		final PlayerState state = new PlayerState();
		state.account = account();
		state.food = config.food();
		// The panel looks at it from another thread.
		state.pins = pins.copy();
		for (Skill skill : Skill.values())
		{
			state.levels.put(skill.name(), client.getRealSkillLevel(skill));
			state.xp.put(skill.name(), client.getSkillExperience(skill));
		}
		final long now = Instant.now().getEpochSecond();
		xpPaces.forEach((skill, pace) ->
		{
			final int perHour = pace.perHour(now);
			if (perHour > 0)
			{
				state.xpPace.put(skill.name(), perHour);
			}
		});
		state.finishedQuests.addAll(finishedQuests);
		if (finishedQuests.contains(FEAST))
		{
			// In case the game does not say it of the parts.
			state.finishedQuests.addAll(data.quests.get(FEAST).quests);
		}
		state.startedQuests.addAll(startedQuests);
		state.questPoints = client.getVarpValue(VarPlayerID.QP);
		addItems(state, relevantIn(client.getItemContainer(InventoryID.INV)));
		addItems(state, relevantIn(client.getItemContainer(InventoryID.WORN)));
		if (bankItems != null)
		{
			addItems(state, bankItems);
			addItems(state, storedPotions);
			state.bankKnown = true;
		}
		addStored(state, groupItems, GROUP_STORAGE);
		state.stored.addAll(seenInGroup);
		seenInGroup.clear();
		PLANK_SACK.forEach((varbit, plank) ->
		{
			final int amount = client.getVarbitValue(varbit);
			if (amount > 0)
			{
				state.items.merge(plank, amount, Integer::sum);
			}
		});
		addStored(state, leprechaun(), "with the tool leprechaun");
		stores.forEach((name, items) -> addStored(state, items, "in your " + name));
		state.opened.addAll(stores.keySet());
		// An ultimate ironman has no bank, so there is nothing to wait for.
		final boolean noBank = state.account == Account.ULTIMATE;
		state.bankKnown |= noBank;
		state.bankOpened = bankOpened || noBank;
		for (int varbit : relevantVarbits)
		{
			if (client.getVarbitValue(varbit) >= DONE_FROM.getOrDefault(varbit, 1))
			{
				state.varbits.add(varbit);
			}
		}
		for (int[] boat : BOATS)
		{
			if (client.getVarbitValue(boat[0]) > 0)
			{
				state.boats.add(client.getVarbitValue(boat[1]));
			}
		}
		data.goals.stream().filter(goal -> goal.diary != null).forEach(goal -> state.diaryTasks.put(goal.id, tasksDone(goal.diary, state)));
		data.sources.stream().filter(source -> source.currency != null && source.currency.varbit > 0)
			.forEach(source -> state.points.put(source.currency.varbit, client.getVarbitValue(source.currency.varbit)));
		if (profileLoaded && hidden.bringBack(state.levels))
		{
			save(KEY_HIDDEN, hidden.save());
		}
		hidden.all().forEach((key, level) ->
		{
			state.hidden.add(key);
			if (level > 0)
			{
				state.hiddenUntil.put(key, level);
			}
		});
		if (!goals.isEmpty())
		{
			state.pinned = goals.get(0);
			state.extraGoals.addAll(goals.subList(1, goals.size()));
		}
		for (CoachData.Source source : data.sources)
		{
			final double perHour = paces.get(source.id).perHour();
			if (perHour > 0)
			{
				state.pace.put(source.id, perHour);
			}
			final int kills = source.kc == null ? 0 : killCount(source.kc) + killCount("the " + source.kc);
			if (kills > 0)
			{
				state.killCounts.put(source.id, kills);
			}
		}
		readSlayerTask(state);
		state.slayerPoints = client.getVarbitValue(VarbitID.SLAYER_POINTS);
		state.slayerStreak = client.getVarbitValue(VarbitID.SLAYER_TASKS_COMPLETED);
		state.wildernessStreak = client.getVarbitValue(VarbitID.SLAYER_WILDERNESS_TASKS_COMPLETED);
		state.slayerMaster = client.getVarbitValue(VarbitID.SLAYER_MASTER);
		state.mortimerTasks = client.getVarpValue(VarPlayerID.SLAYER_MORTIMER_TASKS_COMPLETED);
		readRuns(state);
		readGear(state);
		readWeek(state);
		readAchievements(state);

		final CoachPanel target = panel;
		SwingUtilities.invokeLater(() -> target.showState(state));
	}

	/** Number of tasks done in this diary; it is only complete when the game says so. */
	private int tasksDone(CoachData.Diary diary, PlayerState state)
	{
		if (state.varbits.contains(diary.complete))
		{
			return diary.tasks;
		}
		final long done = diary.each == null ? client.getVarbitValue(diary.count)
			: diary.each.entrySet().stream().filter(task -> client.getVarbitValue(task.getKey()) >= task.getValue()).count();
		return (int) Math.min(done, diary.tasks - 1);
	}

	private void readSlayerTask(PlayerState state)
	{
		final int left = client.getVarpValue(VarPlayerID.SLAYER_COUNT);
		if (left <= 0)
		{
			return;
		}

		final int target = client.getVarpValue(VarPlayerID.SLAYER_TARGET);
		final int row;
		if (target == BOSS_TARGET)
		{
			final List<Integer> bosses = client.getDBRowsByValue(DBTableID.SlayerTaskSublist.ID,
				DBTableID.SlayerTaskSublist.COL_TASK_SUBTABLE_ID, 0, client.getVarbitValue(VarbitID.SLAYER_TARGET_BOSSID));
			if (bosses.isEmpty())
			{
				return;
			}
			row = (Integer) client.getDBTableField(bosses.get(0), DBTableID.SlayerTaskSublist.COL_TASK, 0)[0];
		}
		else
		{
			final List<Integer> tasks = client.getDBRowsByValue(DBTableID.SlayerTask.ID, DBTableID.SlayerTask.COL_ID, 0, target);
			if (tasks.isEmpty())
			{
				return;
			}
			row = tasks.get(0);
		}
		state.slayerTask = (String) client.getDBTableField(row, DBTableID.SlayerTask.COL_NAME_UPPERCASE, 0)[0];
		state.slayerLeft = left;
	}

	/** The potion storage is not part of the bank container, so the game has to count it. */
	private void readStoredPotions()
	{
		final Map<Integer, Integer> found = new HashMap<>();
		for (int potion : client.getEnum(EnumID.POTIONSTORE_POTIONS).getIntVals())
		{
			client.runScript(ScriptID.POTIONSTORE_DOSES, potion);
			final int doses = client.getIntStack()[0];
			final int oneDose = client.getEnum(potion).getIntValue(1);
			if (doses > 0 && relevantItems.contains(oneDose))
			{
				found.put(oneDose, doses);
			}
		}
		if (!found.equals(storedPotions))
		{
			storedPotions = found;
			dirty = true;
			if (profileLoaded)
			{
				save(KEY_POTIONS, found.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.toList()));
			}
		}
	}

	private void readAchievements(PlayerState state)
	{
		if (achievements.isEmpty())
		{
			final EnumComposition monsters = client.getEnum(ACHIEVEMENT_MONSTERS);
			for (int tier = 0; tier < ACHIEVEMENTS.length; tier++)
			{
				for (int id : client.getEnum(ACHIEVEMENTS[tier]).getIntVals())
				{
					final StructComposition task = client.getStructComposition(id);
					final String monster = monsters.getStringValue(task.getIntValue(ACHIEVEMENT_MONSTER));
					if (monster == null)
					{
						continue;
					}
					final Achievement achievement = new Achievement();
					achievement.id = task.getIntValue(ACHIEVEMENT_ID);
					achievement.monster = Achievement.monsterKey(monster);
					achievement.name = task.getStringValue(ACHIEVEMENT_NAME);
					achievement.description = task.getStringValue(ACHIEVEMENT_DESCRIPTION);
					achievement.tier = tier;
					achievements.add(achievement);
				}
			}
		}
		while (state.achievementTiers < ACHIEVEMENT_TIERS.length && client.getVarbitValue(ACHIEVEMENT_TIERS[state.achievementTiers]) == 2)
		{
			state.achievementTiers++;
		}
		state.achievementPoints = client.getVarbitValue(VarbitID.CA_POINTS);
		for (int threshold : ACHIEVEMENT_THRESHOLDS)
		{
			state.achievementThresholds.add(client.getVarbitValue(threshold));
		}
		state.achievements = List.copyOf(achievements);
		for (Achievement task : achievements)
		{
			if (task.id / 32 < ACHIEVED.length && (client.getVarpValue(ACHIEVED[task.id / 32]) & 1 << task.id % 32) != 0)
			{
				state.achieved.add(task.id);
			}
		}
	}

	private boolean isForTrip(int item)
	{
		return trip != null && trip.contains(itemManager.canonicalize(item));
	}

	/** Chooses what to show in the bank, or nothing any more with null. */
	private void prepare(Trip next)
	{
		trip = next;
		lastForgotten = List.of();
		if (next != null)
		{
			showInBank();
			return;
		}
		if (BANK_TAG.equals(bankTags.getActiveTag()))
		{
			bankTags.closeBankTag();
		}
		layoutManager.removeLayout(BANK_TAG);
	}

	private void showInBank()
	{
		if (trip != null && client.getWidget(InterfaceID.Bankmain.UNIVERSE) != null)
		{
			layoutManager.saveLayout(new Layout(BANK_TAG, trip.layout()));
			bankTags.openBankTag(BANK_TAG, BankTagsService.OPTION_HIDE_TAG_NAME | BankTagsService.OPTION_ITEMS_NOT_IN_LAYOUT_AT_BOTTOM);
		}
	}

	/** Runs after the Bank Tags plugin, that opens the last tag by itself. */
	@Subscribe(priority = -1)
	public void onScriptPreFired(ScriptPreFired event)
	{
		if (event.getScriptId() == ScriptID.BANKMAIN_INIT)
		{
			potionsChanged = true;
			if (trip != null)
			{
				showInBank();
			}
			else if (BANK_TAG.equals(bankTags.getActiveTag()))
			{
				bankTags.closeBankTag();
			}
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		if (event.getGroupId() == InterfaceID.BANKMAIN && trip != null)
		{
			final List<String> forgotten = trip.forgotten(carried(), carriedNames());
			if (!forgotten.isEmpty() && !forgotten.equals(lastForgotten))
			{
				notifier.notify(config.forgottenNotification(), "For " + trip.place + " you may still need: " + String.join(", ", forgotten) + ".");
			}
			lastForgotten = forgotten;
		}
	}

	/** Everything in the inventory, worn, and in the rune pouch when that comes along. */
	private Map<Integer, Integer> carried()
	{
		final Map<Integer, Integer> items = new HashMap<>();
		for (int id : new int[]{InventoryID.INV, InventoryID.WORN})
		{
			final ItemContainer container = client.getItemContainer(id);
			if (container != null)
			{
				Arrays.stream(container.getItems()).filter(item -> item.getQuantity() > 0)
					.forEach(item -> items.merge(item.getId(), item.getQuantity(), Integer::sum));
			}
		}
		if (data.supplies.get("pouch").stream().flatMap(pouch -> pouch.ids.stream()).anyMatch(items::containsKey))
		{
			final EnumComposition runes = client.getEnum(EnumID.RUNEPOUCH_RUNE);
			for (int i = 0; i < POUCH_RUNES.length; i++)
			{
				final int amount = client.getVarbitValue(POUCH_AMOUNTS[i]);
				if (amount > 0)
				{
					items.merge(runes.getIntValue(client.getVarbitValue(POUCH_RUNES[i])), amount, Integer::sum);
				}
			}
		}
		return items;
	}

	/** Arrows, bolts or javelins inside Dizana's quiver, that are in no container. */
	private int quiverAmount()
	{
		final int amount = client.getVarpValue(VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO_AMOUNT);
		return amount < Equip.HANDFUL ? 0 : amount;
	}

	private Set<String> carriedNames()
	{
		final Set<String> names = new HashSet<>();
		if (quiverAmount() > 0)
		{
			equip(client.getVarpValue(VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO)).ifPresent(equip -> names.add(equip.name));
		}
		final ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		if (inventory != null && inventory.contains(ItemID.XBOWS_BOLT_POUCH))
		{
			boltPouch().forEach(id -> equip(id).ifPresent(equip -> names.add(equip.name)));
		}
		for (int id : new int[]{InventoryID.INV, InventoryID.WORN})
		{
			wearableIn(client.getItemContainer(id)).forEach(item -> equip(item).ifPresent(equip -> names.add(equip.name)));
		}
		return names;
	}

	private void readRuns(PlayerState state)
	{
		final RunStatus herbs = RunStatus.herbs(this::timeTracking);
		final RunStatus birdhouses = RunStatus.birdhouses(this::timeTracking);
		state.runs.add(herbs);
		state.runs.add(birdhouses);
		notifyWhenReady(herbs, config.herbNotification());
		notifyWhenReady(birdhouses, config.birdhouseNotification());
	}

	private String timeTracking(String key)
	{
		return configManager.getRSProfileConfiguration(TIME_TRACKING, key);
	}

	private void notifyWhenReady(RunStatus run, Notification notification)
	{
		if (!run.ready(Instant.now().getEpochSecond()))
		{
			if (run.planted > 0)
			{
				growing.add(run.name);
			}
			else
			{
				growing.remove(run.name);
			}
		}
		else if (growing.remove(run.name))
		{
			notifier.notify(notification, run.name + " ready.");
		}
	}

	private void hide(Suggestion suggestion)
	{
		if (!profileLoaded)
		{
			return;
		}
		hidden.add(suggestion.key, suggestion.level);
		save(KEY_HIDDEN, hidden.save());
		if (goals.contains(suggestion.key))
		{
			// Something you do not want to see is no longer your goal; this refreshes as well.
			pin(suggestion.key);
			return;
		}
		refresh();
	}

	private void unhide(String key)
	{
		if (profileLoaded)
		{
			hidden.remove(key);
			save(KEY_HIDDEN, hidden.save());
			refresh();
		}
	}

	/** Adds a goal, or takes it away when it already was one. */
	private void pin(String key)
	{
		if (!profileLoaded)
		{
			return;
		}
		if (!goals.remove(key) && goals.size() < PlayerState.MOST_GOALS)
		{
			goals.add(key);
		}
		saveGoals();
	}

	/** Changes what the player wants to be different in the Gear tab. */
	private void change(Consumer<Pins> change)
	{
		if (!profileLoaded)
		{
			return;
		}
		change.accept(pins);
		final String saved = pins.save();
		if (saved.isEmpty())
		{
			configManager.unsetRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_PINS);
		}
		else
		{
			configManager.setRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_PINS, saved);
		}
		refresh();
	}

	/** Puts a goal before the others. */
	private void putFirst(String key)
	{
		if (profileLoaded && goals.remove(key))
		{
			goals.add(0, key);
			saveGoals();
		}
	}

	private void saveGoals()
	{
		if (goals.isEmpty())
		{
			configManager.unsetRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_PINNED);
		}
		else
		{
			// In this order, so not with save().
			configManager.setRSProfileConfiguration(IronmanCoachConfig.GROUP, KEY_PINNED, String.join(",", goals));
		}
		refresh();
	}

	/** Marks a place on the world map, or removes the mark when it was already there. */
	private void showOnMap(Suggestion suggestion)
	{
		final WorldPoint place = new WorldPoint(suggestion.map.get(0), suggestion.map.get(1), 0);
		final boolean shown = mapPoint != null && place.equals(mapPoint.getWorldPoint());
		clearMap();
		if (!shown)
		{
			mapPoint = new WorldMapPoint(place, icon);
			mapPoint.setName("Ironman Coach");
			mapPoint.setTooltip(suggestion.title);
			mapPoint.setSnapToEdge(true);
			mapPoint.setJumpOnClick(true);
			worldMapPointManager.add(mapPoint);
			askRoute();
		}
		showMarked();
	}

	/** Draws a route when the Shortest Path plugin is on; nothing happens without it. */
	private void askRoute()
	{
		eventBus.post(new PluginMessage(SHORTEST_PATH, "path", Map.of("target", mapPoint.getWorldPoint())));
	}

	/** Tells the panel what is marked on the world map, and whether the player can get a route to it. */
	private void showMarked()
	{
		final CoachPanel target = panel;
		if (target == null)
		{
			return;
		}
		final WorldPoint place = mapPoint == null ? null : mapPoint.getWorldPoint();
		final boolean routes = pluginManager.getPlugins().stream()
			.anyMatch(plugin -> SHORTEST_PATH_NAME.equals(plugin.getName()) && pluginManager.isPluginActive(plugin));
		SwingUtilities.invokeLater(() -> target.showMarked(place == null ? null : List.of(place.getX(), place.getY()), routes));
	}

	/** Who turns Shortest Path on after asking for a route gets it right away. */
	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		if (!SHORTEST_PATH_NAME.equals(event.getPlugin().getName()))
		{
			return;
		}
		clientThread.invoke(() ->
		{
			if (event.isLoaded() && mapPoint != null)
			{
				askRoute();
			}
			showMarked();
		});
	}

	private void clearMap()
	{
		if (mapPoint != null)
		{
			worldMapPointManager.remove(mapPoint);
			mapPoint = null;
			eventBus.post(new PluginMessage(SHORTEST_PATH, "clear"));
		}
	}

	private void unhideAll()
	{
		if (profileLoaded)
		{
			hidden.clear();
			save(KEY_HIDDEN, hidden.save());
			refresh();
		}
	}
}
