package com.ironmancoach;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.api.Skill;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.LinkBrowser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class CoachPanel extends PluginPanel
{
	private static final Logger log = LoggerFactory.getLogger(CoachPanel.class);
	/** Levels to go that make an upgrade half as interesting for the list of later. */
	private static final int SOON = 10;
	/** Levels to go from which an upgrade says nothing any more to the player. */
	private static final int TOO_FAR = 75;
	/** Percent between two upgrades that are just as good. */
	private static final double AS_GOOD = 0.1;
	private static final int MOST_UPGRADES = 6;
	private static final int MOST_IN_A_SLOT = 2;
	private static final int MOST_LATER = 4;
	private static final int MOST_TO_BRING = 3;
	private static final int MOST_IN_THE_WAY = 2;
	/** Upgrades that add less than this are left out, in percent. In a run they only count for a part of the fights. */
	private static final double SMALL = 2.5;
	private static final double SMALL_IN_A_RUN = 1;
	/** Skills whose goals are about fighting. */
	private static final Set<String> COMBAT = Set.of("ATTACK", "STRENGTH", "DEFENCE", "RANGED", "MAGIC", "PRAYER", "HITPOINTS", "SLAYER");
	/** Text widths in html pixels, which Swing draws about 1.3 times as wide. */
	private static final int FULL_TEXT = 155;
	private static final int WIDE_TEXT = 112;
	private static final int NARROW_TEXT = 98;
	private static final String HAS_LEVELS_AND_QUESTS = "You have the levels and quests.";
	private static final int HIDDEN_TEXT = 110;
	private static final int BODY_TEXT = 150;
	private static final int HEAD_TEXT = 124;
	/** What fits next to the icon of a card, in real pixels. */
	private static final int HEAD_WIDTH = 162;
	private static final int ROW_TEXT = 94;
	private static final int STEP_TEXT = 140;
	private static final int ITEM_TEXT = 122;
	private static final int SIDE_TEXT = 48;
	/** What fits next to the things to wear, in real pixels. */
	private static final int SIDE_WIDTH = 64;
	/** Numbers with more letters than this are too long for the large font. */
	private static final int LARGE_LETTERS = 7;
	private static final int LEVEL_WIDTH = 16;
	private static final int OPEN_ACHIEVEMENTS = 3;
	/** The places on the body in rows of three, with -1 where the game has none. */
	private static final int[] WORN = {-1, Equip.HEAD, -1, Equip.CAPE, Equip.NECK, Equip.AMMO, Equip.WEAPON, Equip.BODY, Equip.SHIELD, -1, Equip.LEGS, -1, Equip.HANDS, Equip.FEET, Equip.RING};
	/** Letters of a text in a row, which is two or three lines. */
	private static final int LONGEST_LINE = 62;
	private static final int SHORT_LINE = 44;
	private static final int PER_LIST = 4;
	/** Rows for one kind of thing to do, and for each of them on the page with everything. */
	private static final int PER_KIND = 8;
	private static final int PER_KIND_OF_ALL = 2;
	private static final String ISSUES = "https://github.com/Vamanos22/ironman-coach/issues/new";
	/** Combat level from which the better Slayer masters have a lot of different tasks. */
	private static final int MANY_TASKS = 70;
	/** From this number of trips the supplies are fine. */
	private static final int FEW_TRIPS = 5;

	private static final Color GOOD = ColorScheme.PROGRESS_COMPLETE_COLOR;
	private static final Color WARN = ColorScheme.PROGRESS_INPROGRESS_COLOR;
	private static final Color BAD = new Color(255, 100, 90);
	private static final String BOSSES = "Bosses";
	/** Above everything to wear. */
	private static final String OWNED = "Best gear you own";
	/** Lists in the gear view that open with a click. */
	private static final String INSTEAD = "instead";
	private static final String SPECIALS = "specials";
	private static final String EVERYTHING = "everything";
	private static final String ADD = "add";
	private static final int FEW_ROWS = 8;
	/** An upgrade that takes this many hours is a long one, and is only worth it soon when it needs no more than this many for every percent. */
	private static final double LONG = 20;
	private static final double HOURS_A_PERCENT = 4;
	/** A smaller difference than this, in percent, is none. */
	private static final double SAME = 0.05;
	private static final Color SOFT = ColorScheme.LIGHT_GRAY_COLOR;

	/** What the buttons do. Called on the Swing thread. */
	interface Actions
	{
		void hide(Suggestion suggestion);

		/** Brings back one hidden card. */
		void unhide(String key);

		void unhideAll();

		/** Makes this a goal, or no longer one. */
		void pin(String key);

		/** Puts this goal before the others. */
		void first(String key);

		/** Changes what the player wants to be different in the Gear tab. */
		void change(Consumer<Pins> change);

		void showOnMap(Suggestion suggestion);

		/** Shows this trip in the bank from now on, or stops with null. */
		void prepare(Trip trip);
	}

	enum Time
	{
		ANY("No time limit", 0),
		HALF_HOUR("30 minutes", 30),
		THREE_QUARTERS("45 minutes", 45),
		HOUR("1 hour", 60),
		TWO_HOURS("2 hours", 120),
		THREE_HOURS("3 hours", 180);

		private final String label;
		private final int minutes;

		Time(String label, int minutes)
		{
			this.label = label;
			this.minutes = minutes;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	private enum UpgradeTab
	{
		DAMAGE("More damage"), QUICKEST("Quickest"), PROTECTION("Protection");

		private final String text;

		UpgradeTab(String text)
		{
			this.text = text;
		}
	}

	enum View
	{
		NOW("Now"), GEAR("Gear"), SLAYER("Slayer"), WEEK("Week");

		private final String label;

		View(String label)
		{
			this.label = label;
		}
	}

	/** What to show in the list with other things to do. */
	private enum Kind
	{
		ALL("All", null), ITEM("Items", Suggestion.Type.ITEM), QUEST("Quests", Suggestion.Type.QUEST), DIARY("Diaries", Suggestion.Type.DIARY), SKILL("Skills", Suggestion.Type.SKILL);

		private final String label;
		private final Suggestion.Type type;

		Kind(String label, Suggestion.Type type)
		{
			this.label = label;
			this.type = type;
		}
	}

	/** What to do with Slayer tasks. */
	private enum TaskKind
	{
		DO("Do", "Do it", SlayerAdvisor.Verdict.DO), FINE("Fine", "Fine", SlayerAdvisor.Verdict.FINE), SKIP("Skip", "Skip it", SlayerAdvisor.Verdict.SKIP),
		BLOCK("Block", "Block it", SlayerAdvisor.Verdict.BLOCK);

		private final String label;
		private final String advice;
		private final SlayerAdvisor.Verdict verdict;

		TaskKind(String label, String advice, SlayerAdvisor.Verdict verdict)
		{
			this.label = label;
			this.advice = advice;
			this.verdict = verdict;
		}

		private static TaskKind of(SlayerAdvisor.Verdict verdict)
		{
			return Arrays.stream(values()).filter(kind -> kind.verdict == verdict).findFirst().orElse(FINE);
		}
	}

	/** A boss in the gear list. */
	private static class Place
	{
		final CoachData.Source source;

		Place(CoachData.Source source)
		{
			this.source = source;
		}

		@Override
		public String toString()
		{
			return source.label();
		}
	}

	private final CoachData data;
	private final ItemEffects effects;
	/** The style the player picked in the gear view, or null for the best one. */
	private GearAdvisor.Choice chosen;
	private final Advisor advisor;
	private final ItemManager itemManager;
	private final SkillIconManager skillIconManager;
	private final Actions actions;

	private final JComboBox<Mode> modeBox = new JComboBox<>(Mode.values());
	private final JComboBox<Time> timeBox = new JComboBox<>(Time.values());
	private final JPanel choices = new JPanel(new GridLayout(1, 0, 4, 0));
	/** The choices that belong to the view that is open. */
	private final JPanel controls = new JPanel(new DynamicGridLayout(0, 1, 0, 3));
	private final JPanel content = new JPanel(new DynamicGridLayout(0, 1, 0, 5));
	private final Map<View, JButton> viewButtons = new EnumMap<>(View.class);
	/** The place in the gear view, with the field to look for another one. */
	private Place place;
	private final JTextField placeField = new JTextField();
	private final JPanel placeRow = new JPanel(new BorderLayout(4, 0));
	private boolean picking;
	/** True while the name of the place is put in its field. */
	private boolean filling;
	/** The item in the gear view that the player clicked on, or 0. An empty slot is -1 minus its number. */
	private int piece;
	/** What the player clicked on in the inventory, by name, or null. */
	private String bringing;
	private final JTextField bringField = new JTextField();
	private final JPanel bringFound = Look.column(0);
	/** In the gear view, to keep a place at the top of the list. */
	private final JButton star = Look.link("", null, this::favourite);
	/** What else can be worn in a slot, and everything that depends on. */
	private List<GearAdvisor.Setup> lastInstead;
	private List<RunAdvisor.Change> lastChanges;
	private List<Object> lastInsteadFor;
	private UpgradeTab upgradeTab = UpgradeTab.DAMAGE;
	/** What the player opened. */
	private final Set<String> folds = new HashSet<>();
	private TaskKind tasks = TaskKind.DO;
	private final JComboBox<String> groupBox = new JComboBox<>(new String[]{BOSSES, "Raids", "Waves", "Slayer", "Minigames", "Sailing"});
	private final List<Place> places = new ArrayList<>();
	private View view = View.NOW;
	/** The goal whose page is open, or null. */
	private String path;
	/** What is open in the list with other things to do, or null. */
	private String opened;
	private Kind kind = Kind.ALL;
	/** True while the player looks for a goal to add. */
	private boolean adding;
	private final JTextField search = new JTextField();
	private final JPanel found = Look.column(0);
	/** The place the player is going to, or null, and what he had changed in the gear view when that was put in the bank. */
	private String going;
	private Pins goingWith;
	/** The place that is marked on the world map, or null, and whether there can be a route to it. */
	private List<Integer> marked;
	private boolean routes = true;
	private boolean active;
	private boolean showHidden;
	/** The last upgrades, and everything they depend on. */
	private List<GearAdvisor.Upgrade> lastUpgrades;
	private List<Object> lastUpgradesFor;
	private RunResult lastRun;
	/** What the gear for a whole run is being worked out for at the moment, or null. */
	private List<Object> workingOn;
	/** The last damage in every place, what that depends on, and the same for what is being worked out now. */
	private Map<String, Double> lastDamage = Collections.emptyMap();
	private List<Object> lastDamageFor;
	private List<Object> damageFor;
	private PlayerState state;

	/** The gear for a whole run with its upgrades, and everything that depends on. */
	private static class RunResult
	{
		String place;
		List<Object> reasons;
		RunAdvisor run;
		List<GearAdvisor.Upgrade> upgrades;
	}

	CoachPanel(CoachData data, Advisor advisor, ItemManager itemManager, SkillIconManager skillIconManager, Actions actions)
	{
		this.data = data;
		this.effects = new ItemEffects(data);
		this.advisor = advisor;
		this.itemManager = itemManager;
		this.skillIconManager = skillIconManager;
		this.actions = actions;

		final JLabel title = new JLabel("Ironman Coach");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		add(title);

		final JPanel views = new JPanel(new GridLayout(1, 0, 0, 0));
		views.setOpaque(false);
		views.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.DARKER_GRAY_COLOR));
		for (View v : View.values())
		{
			final JButton button = Look.tab(v.label, FontManager.getRunescapeFont(), false, 3, () -> show(v));
			viewButtons.put(v, button);
			views.add(button);
		}
		add(views);

		data.sources.stream().filter(source -> source.target != null || source.outfit != null).forEach(source -> places.add(new Place(source)));
		data.places.forEach(source -> places.add(new Place(source)));
		// A raid or a series of waves is one run with one set of gear, so its separate rooms are not in the list.
		places.removeIf(other -> "Raids|Waves".contains(other.source.group) && other.source.run == null);
		places.sort(Comparator.comparing(Place::toString));
		place = first(BOSSES);
		groupBox.setFocusable(false);
		groupBox.setFont(FontManager.getRunescapeSmallFont());
		groupBox.addActionListener(e ->
		{
			final String group = (String) groupBox.getSelectedItem();
			if (!group.equals(place.source.group))
			{
				pick(first(group));
			}
		});
		prepareField(placeField, () ->
		{
			if (placeField.isFocusOwner() && !filling)
			{
				picking = true;
				rebuild();
			}
		});
		placeField.setText(place.toString());
		placeField.setToolTipText("Click to choose, or type a name");
		placeField.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (!picking)
				{
					picking = true;
					rebuild();
					SwingUtilities.invokeLater(placeField::selectAll);
				}
			}
		});
		placeField.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				// Going to another window and back does not close the list.
				if (picking && !e.isTemporary())
				{
					pick(place);
				}
			}
		});
		final JPanel searchPlace = new JPanel(new BorderLayout());
		searchPlace.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		final JLabel glass = new JLabel(Look.GLASS);
		glass.setBorder(BorderFactory.createEmptyBorder(0, 7, 0, 0));
		searchPlace.add(glass, BorderLayout.WEST);
		searchPlace.add(placeField, BorderLayout.CENTER);
		groupBox.setPreferredSize(new Dimension(82, 25));
		placeRow.setOpaque(false);
		placeRow.add(groupBox, BorderLayout.WEST);
		placeRow.add(searchPlace, BorderLayout.CENTER);
		star.setPreferredSize(new Dimension(15, 25));
		star.setHorizontalAlignment(SwingConstants.CENTER);
		placeRow.add(star, BorderLayout.EAST);
		prepareField(bringField, this::findToBring);

		prepareField(search, this::find);
		choices.setOpaque(false);
		choices.add(modeBox);
		choices.add(timeBox);
		modeBox.setToolTipText("The kind of thing to do");
		timeBox.setToolTipText("The time you have");
		modeBox.setFont(FontManager.getRunescapeSmallFont());
		timeBox.setFont(FontManager.getRunescapeSmallFont());
		modeBox.setFocusable(false);
		modeBox.addActionListener(e -> rebuild());
		timeBox.setFocusable(false);
		timeBox.addActionListener(e -> rebuild());
		controls.setOpaque(false);
		add(controls);

		content.setBackground(ColorScheme.DARK_GRAY_COLOR);
		add(content);
		rebuild();
	}

	private static void prepareField(JTextField field, Runnable typed)
	{
		field.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		field.setForeground(Color.WHITE);
		field.setCaretColor(Color.WHITE);
		field.setFont(FontManager.getRunescapeSmallFont());
		field.setBorder(BorderFactory.createEmptyBorder(6, 7, 6, 7));
		field.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				typed.run();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				typed.run();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				typed.run();
			}
		});
	}

	/** Shows the advice for an account, or the login hint when there is none. */
	void showState(PlayerState state)
	{
		this.state = state;
		if (state == null)
		{
			going = null;
			lastRun = null;
			workingOn = null;
			lastDamage = Collections.emptyMap();
			lastDamageFor = null;
			damageFor = null;
		}
		// Nothing moves while the player is typing.
		if (active && !(state != null && (adding && search.isFocusOwner() || picking && placeField.isFocusOwner() || bringField.isShowing() && bringField.isFocusOwner())))
		{
			rebuild();
		}
	}

	@Override
	public void onActivate()
	{
		active = true;
		rebuild();
	}

	/** Choosing gear takes a while, so nothing is done while the panel is closed. */
	@Override
	public void onDeactivate()
	{
		active = false;
	}

	/** Picks the time the player has. */
	void setTime(Time time)
	{
		timeBox.setSelectedItem(time);
	}

	void show(View view)
	{
		this.view = view;
		path = null;
		rebuild();
	}

	/** Opens the gear for a boss. */
	void showGear(String source)
	{
		places.stream().filter(other -> other.source.id.equals(source)).findFirst().ifPresent(this::pick);
		show(View.GEAR);
	}

	private Place first(String group)
	{
		return places.stream().filter(other -> group.equals(other.source.group)).findFirst().orElseThrow(IllegalStateException::new);
	}

	/** Places that count for a Slayer task, the task monster itself first. */
	private List<Place> placesFor(String task)
	{
		return places.stream()
			.filter(place -> place.source.isFor(task))
			.sorted(Comparator.comparing((Place place) -> !"Slayer".equals(place.source.group)))
			.collect(Collectors.toList());
	}

	void showMarked(List<Integer> map, boolean withRoutes)
	{
		marked = map;
		routes = withRoutes;
		rebuild();
	}

	private void rebuild()
	{
		if (state == null || view != View.NOW || path != null && advisor.name(path) == null)
		{
			path = null;
		}
		viewButtons.forEach((v, button) -> Look.mark(button, v == view, 3));
		final JPanel above = view == View.NOW && path == null ? choices : view == View.GEAR ? placeRow : null;
		if (above == null || above.getParent() != controls)
		{
			// Only when it changes, because the player can be typing in there.
			controls.removeAll();
			if (above != null)
			{
				controls.add(above);
			}
			controls.revalidate();
		}
		final boolean favourite = state != null && state.pins.favourites().contains(place.source.id);
		star.setIcon(favourite ? Look.STAR : Look.NO_STAR);
		star.setToolTipText(favourite ? "Take this out of your favourites" : "Keep this at the top of the list");
		content.removeAll();
		if (state == null)
		{
			content.add(text("Log in to get advice.", SOFT, FULL_TEXT));
		}
		else
		{
			if (!state.bankKnown)
			{
				content.add(text("Open your bank once, so the plugin knows which items you have.", WARN, FULL_TEXT));
			}
			data.stores.stream().filter(store -> store.accounts != null && store.isFor(state) && state.owns(store.items) && !state.opened.contains(store.name))
				.forEach(store -> content.add(text("Check your " + store.name + " once, so the plugin knows what is in it.", WARN, FULL_TEXT)));
			switch (view)
			{
				case GEAR:
					fillGear();
					break;
				case SLAYER:
					fillSlayer();
					break;
				case WEEK:
					fillWeek();
					break;
				default:
					fill();
			}
		}
		if (state != null && (view != View.NOW || path != null))
		{
			content.add(reportLink());
		}
		content.revalidate();
		content.repaint();
	}

	private void fill()
	{
		final Mode mode = (Mode) modeBox.getSelectedItem();
		findDamage();
		final List<Suggestion> advice = advisor.advise(state, mode);
		// The goals stay the same, whatever the player feels like now.
		final List<Suggestion> all = mode == Mode.ALL ? advice : advisor.advise(state, Mode.ALL);
		if (path != null)
		{
			addPath(all);
			return;
		}
		addNow();
		addGoals(all);
		final List<Suggestion> playable = advice.stream()
			.filter(s -> s.type != Suggestion.Type.LOCKED)
			.collect(Collectors.toList());
		if (playable.size() < 2)
		{
			// The row to choose a kind is not there then.
			kind = Kind.ALL;
		}
		if (playable.isEmpty())
		{
			content.add(text("Nothing found for this choice.", SOFT, FULL_TEXT));
		}
		else
		{
			addPlan(playable.get(0));
			content.add(Look.section("Do this now", ""));
			content.add(mainCard(playable.get(0)));
			addSupplies(playable.get(0));
			addOthers(playable.subList(1, playable.size()));
		}
		addAlmost(advice);
		addFooter();
	}

	/** What is different in the advice for this kind of account, or an empty text. */
	private String forAccount()
	{
		return state.account == Account.ULTIMATE ? "<br>You are an ultimate ironman: the times are for players with a bank, so most things take longer for you."
			: state.account.isHardcore() ? "<br>You are a hardcore ironman: fights wait until you have every recommended level, and the Wilderness comes last." : "";
	}

	/** What the signs on the page mean, and what the player has hidden, to bring back one by one or all at once. */
	private void addFooter()
	{
		final List<String> hidden = state.hidden.stream().filter(key -> advisor.title(key, state) != null)
			.sorted(Comparator.comparing(key -> advisor.title(key, state))).collect(Collectors.toList());
		final JLabel legend = text("~ is an estimate. A time without it comes from the wiki or from your own pace. Times are averages; drops can take much longer." + forAccount(), SOFT, FULL_TEXT);
		legend.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
		content.add(legend);
		content.add(Look.sides(reportLink(), hidden.isEmpty() ? null : Look.link(showHidden ? "Close" : hidden.size() + " hidden", "See what you have hidden, and bring it back", () ->
		{
			showHidden = !showHidden;
			rebuild();
		})));
		if (!showHidden || hidden.isEmpty())
		{
			return;
		}
		final JPanel list = box();
		for (String key : hidden)
		{
			final Integer level = state.hiddenUntil.get(key);
			list.add(Look.sides(text(advisor.title(key, state) + (level == null ? "" : ", until level " + level), SOFT, HIDDEN_TEXT),
				Look.button("Show", "Bring this one back", () -> actions.unhide(key))));
		}
		content.add(list);
		if (hidden.size() > 1)
		{
			content.add(Look.button("Bring back all " + hidden.size(), "Bring back everything you have hidden", actions::unhideAll));
		}
	}

	private JButton reportLink()
	{
		return Look.link("Report wrong info", "Opens a form on GitHub, where you see it before you send it", () -> report(page(), null));
	}

	/** The current Slayer task and the runs, whatever the chosen mode is. */
	private void addNow()
	{
		if (state.slayerTask != null)
		{
			content.add(text("Task: " + state.slayerLeft + " " + state.slayerTask, Color.WHITE, FULL_TEXT));
			final SlayerAdvisor.Advice advice = new SlayerAdvisor(data, state).advise(state.slayerTask);
			if (advice.verdict == SlayerAdvisor.Verdict.SKIP || advice.verdict == SlayerAdvisor.Verdict.BLOCK)
			{
				content.add(text("Consider a " + advice.verdict.name().toLowerCase() + ". " + advice.text, WARN, FULL_TEXT));
			}
		}
		final long now = Instant.now().getEpochSecond();
		for (RunStatus run : state.runs)
		{
			if (!run.known())
			{
				continue;
			}
			if (run.planted == 0)
			{
				content.add(text(run.name + ": all empty", WARN, FULL_TEXT));
			}
			else if (run.ready(now))
			{
				content.add(text(run.name + ": ready!", GOOD, FULL_TEXT));
			}
			else
			{
				content.add(text(run.name + ": ready in " + ((run.readyAt - now) / 60 + 1) + " min", SOFT, FULL_TEXT));
			}
		}
	}

	/** The goals of the player in his own order, each with how far he is. A click shows the way there. */
	private void addGoals(List<Suggestion> all)
	{
		final List<String> goals = state.goals().stream().filter(key -> advisor.name(key) != null).collect(Collectors.toList());
		content.add(Look.section("Your goals", goals.size() + " of " + PlayerState.MOST_GOALS));
		final JPanel tiles = new JPanel(new GridLayout(1, PlayerState.MOST_GOALS, 4, 0));
		tiles.setOpaque(false);
		for (String key : goals)
		{
			tiles.add(tile(new GoalPath(data, advisor, state, key, cardOf(key, all), false), key, tiles.getComponentCount() + 1));
		}
		if (full() == null)
		{
			final JComponent free = Look.free();
			free.setToolTipText("Add a goal");
			Look.click(free, () ->
			{
				adding = !adding;
				search.setText("");
				rebuild();
				search.requestFocusInWindow();
			});
			tiles.add(free);
		}
		while (tiles.getComponentCount() < PlayerState.MOST_GOALS)
		{
			tiles.add(new JLabel());
		}
		content.add(tiles);
		if (full() != null)
		{
			adding = false;
		}
		if (adding)
		{
			content.add(search);
			content.add(found);
			find();
		}
		else if (!goals.isEmpty())
		{
			content.add(text("Click on a goal to see the way there.", SOFT, FULL_TEXT));
		}
		else
		{
			content.add(text("Pick up to " + PlayerState.MOST_GOALS + " goals. What they need comes first in the advice.", SOFT, FULL_TEXT));
		}
	}

	private static Suggestion cardOf(String key, List<Suggestion> all)
	{
		return all.stream().filter(s -> s.key.equals(key)).findFirst().orElse(null);
	}

	private JPanel tile(GoalPath way, String key, int number)
	{
		final Color color = number == 1 ? Look.ORANGE : SOFT;
		final JPanel tile = new JPanel(new BorderLayout(0, 2))
		{
			@Override
			protected void paintChildren(Graphics g)
			{
				super.paintChildren(g);
				g.setFont(FontManager.getRunescapeSmallFont());
				g.setColor(color);
				g.drawString(Integer.toString(number), 4, 14);
			}
		};
		tile.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		tile.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
		final boolean ready = way.part >= 1 && way.waiting == null;
		final JLabel label = Look.small(way.label, ready ? GOOD : way.waiting != null ? WARN : Look.PLAIN);
		label.setHorizontalAlignment(SwingConstants.CENTER);
		tile.add(icon(way.icon, way.skill), BorderLayout.NORTH);
		tile.add(label, BorderLayout.CENTER);
		tile.add(Look.bar(way.part, ready ? GOOD : Look.ORANGE, 3), BorderLayout.SOUTH);
		tile.setToolTipText(way.name + ": " + way.text);
		Look.click(tile, () -> showPath(key));
		final JPopupMenu menu = new JPopupMenu();
		if (number > 1)
		{
			addItem(menu, "Make it number 1", () -> actions.first(key));
		}
		addItem(menu, "Stop this goal", () -> actions.pin(key));
		tile.setComponentPopupMenu(menu);
		return tile;
	}

	/** What the player can pick as a goal, for what he typed. */
	private void find()
	{
		found.removeAll();
		final String words = search.getText().trim().toLowerCase();
		if (words.length() < 2)
		{
			found.add(text("Type the name of an item, quest, diary or skill.", SOFT, FULL_TEXT));
		}
		else if (state != null)
		{
			advisor.keys(state).stream().filter(key -> !state.isGoal(key) && advisor.name(key).toLowerCase().contains(words))
				.sorted(Comparator.comparing((String key) -> !advisor.name(key).toLowerCase().startsWith(words)).thenComparing(advisor::name)).limit(PER_KIND)
				.forEach(key -> found.add(Look.link(advisor.name(key), "Make this my goal", () ->
				{
					adding = false;
					actions.pin(key);
					rebuild();
				})));
			if (found.getComponentCount() == 0)
			{
				found.add(text("Nothing found, or you already have it.", SOFT, FULL_TEXT));
			}
		}
		found.revalidate();
		found.repaint();
	}

	/** Shows the way to something, whether it is a goal or not. */
	void showPath(String key)
	{
		view = View.NOW;
		path = key;
		rebuild();
		getScrollPane().getVerticalScrollBar().setValue(0);
	}

	/** The page of one goal: how far the player is, and everything that is left in the order to do it. */
	private void addPath(List<Suggestion> all)
	{
		final String key = path;
		final GoalPath way = new GoalPath(data, advisor, state, key, cardOf(key, all), true);
		final JButton back = Look.link("All goals", "Back to the page with all your goals", () ->
		{
			path = null;
			rebuild();
		});
		back.setIcon(Look.BACK);
		content.add(back);

		final JPanel card = Look.card();
		card.add(head(icon(way.icon, way.skill), way.name, way.text, Look.label(way.hours > 0 && !way.done ? "~" + shortTime(way.hours) : "", FontManager.getRunescapeFont(), Color.WHITE)));
		card.add(Look.bar(way.part, way.part >= 1 && way.waiting == null ? GOOD : Look.ORANGE, 4));
		final String about = (way.why + (way.hasLevels() && way.hours > 0 && !way.done ? " The time is without the levels you still have to train." : "")).trim();
		if (!about.isEmpty())
		{
			final JPanel body = body();
			body.add(text(about, Look.PLAIN, BODY_TEXT));
			card.add(body);
		}
		content.add(card);

		final int size = way.steps.size();
		content.add(Look.section("The way there", size == 0 ? "" : size + (size == 1 ? " step" : " steps")));
		if (way.steps.stream().anyMatch(step -> !step.onTheWay.isEmpty()))
		{
			content.add(text("An orange number is the level that something needs.", SOFT, FULL_TEXT));
		}
		final JPanel steps = Look.column(0);
		for (int i = 0; i < size; i++)
		{
			steps.add(step(way.steps.get(i), Look.number(i + 1, i == 0), i == 0 ? Color.WHITE : Look.PLAIN, i == 0));
		}
		final JLabel flag = new JLabel(way.done ? Look.CHECK : Look.FLAG);
		flag.setPreferredSize(new Dimension(Look.SQUARE, Look.SQUARE));
		flag.setVerticalAlignment(SwingConstants.TOP);
		flag.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
		steps.add(step(way.end, flag, Look.ORANGE, size == 0));
		content.add(steps);

		final JPanel buttons = new JPanel(new GridLayout(1, 0, 4, 0));
		buttons.setOpaque(false);
		if (!state.isGoal(key))
		{
			buttons.add(goalButton(key, "Make this my goal"));
		}
		else
		{
			if (!key.equals(state.pinned))
			{
				buttons.add(Look.button("Make it number 1", "Puts this goal before the others", () -> actions.first(key)));
			}
			buttons.add(Look.button("Stop this goal", "No longer my goal", () ->
			{
				path = null;
				actions.pin(key);
				rebuild();
			}));
		}
		content.add(buttons);
	}

	private JPanel step(GoalPath.Step step, JComponent sign, Color color, boolean now)
	{
		final JPanel lines = Look.column(4);
		lines.setBorder(BorderFactory.createEmptyBorder(3, 0, 12, 0));
		final JLabel name = text(step.name, color, STEP_TEXT - 38);
		name.setFont(FontManager.getRunescapeFont());
		final JLabel time = Look.small(step.hours > 0 ? "~" + shortTime(step.hours) : "", SOFT);
		time.setVerticalAlignment(SwingConstants.TOP);
		time.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
		lines.add(Look.sides(name, time));
		step.missing.forEach(line -> lines.add(signed(Look.CROSS, capital(line), BAD, STEP_TEXT)));
		step.levels.forEach((skill, level) -> lines.add(amount(Advisor.skillName(skill), state.level(skill), level)));
		step.notes.forEach(note -> lines.add(text(brief(note), SOFT, STEP_TEXT)));
		addBringing(lines, step.bring, Integer.MAX_VALUE, STEP_TEXT);
		step.onTheWay.forEach((level, names) ->
		{
			final JLabel number = Look.small(Integer.toString(level), Look.ORANGE);
			number.setVerticalAlignment(SwingConstants.TOP);
			number.setToolTipText("Needs level " + level);
			number.setPreferredSize(new Dimension(LEVEL_WIDTH, number.getPreferredSize().height));
			final JPanel line = Look.sides(text(capital(String.join(", ", names)), Look.PLAIN, STEP_TEXT - 17), null);
			line.add(number, BorderLayout.WEST);
			lines.add(line);
		});
		if (step.more > 0)
		{
			lines.add(text("and " + step.more + " more", SOFT, STEP_TEXT));
		}
		if (now && (step.map != null || step.wiki != null))
		{
			final JPanel buttons = new JPanel(new GridLayout(1, 0, 4, 0));
			buttons.setOpaque(false);
			if (step.map != null)
			{
				final Suggestion place = new Suggestion();
				place.title = step.name;
				place.map = step.map;
				buttons.add(mapButton("Map", place));
			}
			if (step.wiki != null)
			{
				buttons.add(Look.button("Wiki", "Open on the OSRS Wiki", () -> openWiki(step.wiki)));
			}
			lines.add(buttons);
			addMarked(lines, step.map, STEP_TEXT);
		}
		final JPanel all = new JPanel(new BorderLayout(7, 0));
		all.setOpaque(false);
		final JPanel left = new JPanel(new BorderLayout());
		left.setOpaque(false);
		left.add(sign, sign instanceof JLabel ? BorderLayout.NORTH : BorderLayout.CENTER);
		all.add(left, BorderLayout.WEST);
		all.add(lines, BorderLayout.CENTER);
		return all;
	}

	/** Why there can be no other goal, or null when there can. */
	private String full()
	{
		return state.goals().size() < PlayerState.MOST_GOALS ? null : "You have " + PlayerState.MOST_GOALS + " goals. Take one away first.";
	}

	private void addPlan(Suggestion main)
	{
		final int minutes = ((Time) timeBox.getSelectedItem()).minutes;
		if (minutes == 0)
		{
			return;
		}
		content.add(Look.section("Your plan", ""));
		final JPanel plan = box();
		for (SessionPlanner.Block block : SessionPlanner.plan(state.runs, main.title, minutes, Instant.now().getEpochSecond()))
		{
			plan.add(text(block.minutes + " min: " + block.what, block.what.equals(main.title) ? Color.WHITE : GOOD, FULL_TEXT - 10));
		}
		content.add(plan);
	}

	/** Everything else to do, by kind, with the best one first. */
	private void addOthers(List<Suggestion> rest)
	{
		if (rest.isEmpty())
		{
			return;
		}
		final List<Suggestion> picked = rest.stream().filter(s -> kind.type == null || s.type == kind.type).collect(Collectors.toList());
		final Map<Suggestion.Type, Integer> count = new EnumMap<>(Suggestion.Type.class);
		// One kind does not push out the others on the page with all of them.
		final List<Suggestion> shown = picked.stream().filter(s -> count.merge(s.type, 1, Integer::sum) <= (kind.type == null ? PER_KIND_OF_ALL : PER_KIND)).collect(Collectors.toList());
		content.add(Look.section("Or do this", shown.size() == picked.size() ? "" : "best " + shown.size() + " of " + picked.size()));
		final JPanel tabs = new JPanel(new GridLayout(1, 0, 0, 0));
		tabs.setOpaque(false);
		for (Kind other : Kind.values())
		{
			tabs.add(Look.tab(other.label, FontManager.getRunescapeSmallFont(), other == kind, 2, () ->
			{
				kind = other;
				opened = null;
				rebuild();
			}));
		}
		content.add(tabs);
		if (shown.isEmpty())
		{
			content.add(text("No " + kind.label.toLowerCase() + " for you right now.", WARN, FULL_TEXT));
			return;
		}
		final JPanel list = Look.column(2);
		shown.forEach(s -> list.add(row(s)));
		content.add(list);
	}

	/** One line for something to do, which opens with a click. */
	private JPanel row(Suggestion s)
	{
		final boolean open = s.key.equals(opened);
		final JPanel names = Look.column(2);
		final JLabel title = text(s.title, Color.WHITE, ROW_TEXT);
		title.setFont(FontManager.getRunescapeFont());
		names.add(title);
		addShort(names, s);

		final JPanel right = Look.column(5);
		final JLabel time = Look.small(clock(s), Look.PLAIN);
		time.setHorizontalAlignment(SwingConstants.RIGHT);
		right.add(time);
		final JPanel signs = Look.sides(null, new JLabel(open ? Look.UP : Look.DOWN));
		if (state.isGoal(s.key))
		{
			final JLabel flag = new JLabel(Look.FLAG);
			flag.setHorizontalAlignment(SwingConstants.RIGHT);
			signs.add(flag, BorderLayout.CENTER);
		}
		right.add(signs);
		final JPanel corner = new JPanel(new BorderLayout());
		corner.setOpaque(false);
		corner.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
		corner.add(right, BorderLayout.NORTH);

		final JPanel top = Look.sides(names, corner);
		top.add(icon(s.icon, s.skill), BorderLayout.WEST);
		top.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 7));
		top.setComponentPopupMenu(menu(s));
		Look.click(top, () ->
		{
			opened = open ? null : s.key;
			rebuild();
		});
		final JPanel row = Look.card();
		row.add(top);
		if (open)
		{
			final JPanel body = body();
			addDetails(body, s, s.type != Suggestion.Type.ITEM || s.where.length() > LONGEST_LINE);
			if (s.type == Suggestion.Type.SKILL)
			{
				s.also.forEach(way -> body.add(text("Or: " + brief(way) + ".", SOFT, BODY_TEXT)));
			}
			body.add(buttons(s));
			row.add(body);
		}
		return row;
	}

	/** What tells this one apart from the others, in a line or two. */
	private static void addShort(JPanel lines, Suggestion s)
	{
		if (s.waiting != null)
		{
			lines.add(text(s.waiting, WARN, ROW_TEXT));
			return;
		}
		final List<String> steps = steps(s.where);
		// For a skill the way to train says enough; its pace and what it takes are one click away.
		final String line = s.type == Suggestion.Type.QUEST ? s.reason : s.type == Suggestion.Type.DIARY && s.kills != null ? s.kills + "."
			: s.type == Suggestion.Type.SKILL ? steps.get(steps.size() - 1).replaceFirst(", about \\d+k XP per hour.*", "") : s.where;
		lines.add(text(brief(start(line, LONGEST_LINE)), SOFT, ROW_TEXT));
		if (s.type == Suggestion.Type.SKILL && s.why != null)
		{
			// Without a reason "Construction 90 to 91" looks like a random level.
			lines.add(text(start(s.why, LONGEST_LINE), Look.PLAIN, ROW_TEXT));
		}
		if (s.risk != null && !s.safe)
		{
			lines.add(text(s.risk, BAD, ROW_TEXT));
		}
		else if (s.wild)
		{
			lines.add(text("In the Wilderness: other players can attack you.", WARN, ROW_TEXT));
		}
		if (!s.advised.isEmpty())
		{
			lines.add(text("Recommended first: " + s.advised.size(), WARN, ROW_TEXT));
		}
	}

	private static String start(String text, int most)
	{
		if (text.length() <= most)
		{
			return text;
		}
		final String start = text.substring(0, most);
		return start.substring(0, Math.max(start.lastIndexOf(' '), most / 2)).replaceFirst("[ ,.:;(]+$", "") + "…";
	}

	/** What is not possible yet of the kind that was picked, closest first, with the first thing that is missing. A click shows the whole way there. */
	private void addAlmost(List<Suggestion> all)
	{
		final List<Suggestion> picked = all.stream().filter(s -> s.type == Suggestion.Type.LOCKED && !state.isGoal(s.key))
			.filter(s -> kind.type == null || s.later == kind.type).limit(PER_LIST).collect(Collectors.toList());
		if (picked.isEmpty())
		{
			return;
		}
		content.add(Look.section("For later", "click for the way there"));
		final JPanel list = Look.column(2);
		for (Suggestion s : picked)
		{
			final JPanel names = Look.column(3);
			final JLabel title = text(s.title, Color.WHITE, ROW_TEXT - 6);
			title.setFont(FontManager.getRunescapeFont());
			names.add(title);
			final int more = s.missing.size() - 1;
			names.add(text(capital(brief(start(s.missing.get(0).replace("levels that make this doable: ", "advised: "), SHORT_LINE))) + (more > 0 ? " and " + more + " more" : ""), BAD, ROW_TEXT - 6));
			names.add(Look.bar(new GoalPath(data, advisor, state, s.key, s, false).part, Look.PLAIN, 2));
			final JPanel right = new JPanel(new GridBagLayout());
			right.setOpaque(false);
			final JButton goal = goalButton(s.key, "Goal");
			goal.setPreferredSize(new Dimension(38, goal.getPreferredSize().height));
			right.add(goal);
			final JPanel row = Look.sides(names, right);
			row.add(icon(s.icon, s.skill), BorderLayout.WEST);
			row.setOpaque(true);
			row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			row.setBorder(BorderFactory.createEmptyBorder(4, 0, 6, 5));
			row.setToolTipText("See the way there");
			row.setComponentPopupMenu(menu(s));
			Look.click(row, () -> showPath(s.key));
			list.add(row);
		}
		content.add(list);
	}

	/** Sets or removes a goal; grey when there is no place for another one. */
	private JButton goalButton(String key, String name)
	{
		final boolean goal = state.isGoal(key);
		final boolean can = goal || full() == null;
		final JButton button = Look.button(name, goal ? "No longer my goal" : can ? "What it needs comes first in the advice" : full(), () ->
		{
			if (can)
			{
				actions.pin(key);
			}
		});
		button.setForeground(goal ? Look.ORANGE : can ? Color.WHITE : ColorScheme.MEDIUM_GRAY_COLOR);
		button.setIcon(goal ? Look.FLAG : null);
		return button;
	}

	/** The name of what a card is about on a warm ground, with how far the player is and the time. */
	private static JPanel head(JLabel icon, String name, String left, JLabel right)
	{
		final JPanel names = Look.column(3);
		JLabel title = Look.label(name, FontManager.getRunescapeBoldFont(), Look.ORANGE);
		if (title.getPreferredSize().width > HEAD_WIDTH)
		{
			title = text(name, Look.ORANGE, HEAD_TEXT);
			title.setFont(FontManager.getRunescapeBoldFont());
		}
		names.add(title);
		names.add(Look.sides(Look.small(left, Look.PLAIN), right));
		final JPanel head = Look.sides(names, null);
		head.add(icon, BorderLayout.WEST);
		head.setOpaque(true);
		head.setBackground(Look.WARM);
		head.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 7));
		return head;
	}

	private static JPanel body()
	{
		final JPanel body = Look.column(6);
		body.setBorder(BorderFactory.createEmptyBorder(6, 7, 7, 7));
		return body;
	}

	private JPanel mainCard(Suggestion s)
	{
		final JPanel card = Look.card();
		card.setComponentPopupMenu(menu(s));
		card.add(head(icon(s.icon, s.skill), s.title, s.type == Suggestion.Type.QUEST ? "Quest" : s.left != null ? s.left : "Item",
			Look.label(clock(s), FontManager.getRunescapeFont(), Color.WHITE)));
		card.add(Look.bar(s.part, Look.ORANGE, 4));
		final JPanel body = body();
		addDetails(body, s, true);
		body.add(buttons(s));
		card.add(body);
		if (s.type == Suggestion.Type.SKILL && !s.also.isEmpty())
		{
			card.add(fold(s.also.size() + (s.also.size() == 1 ? " other way" : " other ways"), "ways", ""));
			if (open("ways"))
			{
				final JPanel ways = body();
				s.also.forEach(way -> ways.add(text(brief(way) + ".", SOFT, BODY_TEXT)));
				card.add(ways);
			}
		}
		return card;
	}

	/** Everything there is to know. Where to go is left out when it is above it already. */
	private void addDetails(JPanel lines, Suggestion s, boolean where)
	{
		if (s.waiting != null)
		{
			lines.add(text(s.waiting, WARN, BODY_TEXT));
		}
		final List<String> steps = where ? steps(s.where) : Collections.emptyList();
		for (int i = 0; i < steps.size(); i++)
		{
			if (steps.size() == 1)
			{
				lines.add(text(brief(steps.get(i)), Color.WHITE, BODY_TEXT));
				continue;
			}
			final JLabel number = Look.small(Integer.toString(i + 1), Look.ORANGE);
			number.setVerticalAlignment(SwingConstants.TOP);
			final JPanel step = Look.sides(text(brief(steps.get(i)), Color.WHITE, BODY_TEXT - 10), null);
			step.add(number, BorderLayout.WEST);
			lines.add(step);
		}
		for (Training.Stuff stuff : s.stuff)
		{
			final JPanel need = stuff.have < 0 ? Look.sides(Look.small(capital(stuff.name), Color.WHITE), Look.small(Advisor.number(stuff.amount), Color.WHITE))
				: amount(capital(stuff.name), stuff.have, stuff.amount);
			if (!stuff.how.isEmpty())
			{
				final JPanel both = Look.column(4);
				both.add(need);
				both.add(text(brief(stuff.how) + ".", SOFT, BODY_TEXT));
				lines.add(both);
				continue;
			}
			lines.add(need);
		}
		s.coins.forEach(line -> lines.add(text(brief(line) + ".", WARN, BODY_TEXT)));
		lines.add(text(s.why, SOFT, BODY_TEXT));
		if (s.together != null)
		{
			lines.add(text(s.together, GOOD, BODY_TEXT));
		}
		if (!does(s).isEmpty())
		{
			lines.add(text(does(s), SOFT, BODY_TEXT));
		}
		if (!s.also.isEmpty() && s.type != Suggestion.Type.SKILL)
		{
			lines.add(text("Also from here: " + String.join(", ", s.also) + ".", SOFT, BODY_TEXT));
		}
		if (s.rest != null)
		{
			lines.add(signed(Look.CHECK, HAS_LEVELS_AND_QUESTS, GOOD, BODY_TEXT));
			if (!s.rest.isEmpty())
			{
				lines.add(text(s.rest, Look.PLAIN, BODY_TEXT));
			}
		}
		if (s.checked && s.advised.isEmpty() && s.waiting == null)
		{
			lines.add(signed(Look.CHECK, "You meet the requirements.", GOOD, BODY_TEXT));
		}
		else if (s.checked && !s.advised.isEmpty())
		{
			lines.add(text("You can do this, but recommended first: " + brief(String.join(", ", s.advised)) + ".", WARN, BODY_TEXT));
		}
		if (s.risk != null)
		{
			lines.add(text(s.risk, s.safe ? GOOD : BAD, BODY_TEXT));
		}
		if (s.kills != null && s.type != Suggestion.Type.DIARY)
		{
			lines.add(text(brief(s.kills) + ".", Look.PLAIN, BODY_TEXT));
		}
		if (s.saved != null)
		{
			lines.add(text(s.saved, Color.WHITE, BODY_TEXT));
		}
		if (s.costs != null)
		{
			lines.add(text(brief(s.earn == null ? s.costs : s.costs + " " + s.earn), s.earn == null ? Color.WHITE : WARN, BODY_TEXT));
		}
		// How much is left of a skill is at the top of the card already.
		final String tip = s.tip == null || s.type != Suggestion.Type.SKILL ? s.tip : capital(s.tip.substring(s.left.length()).replaceFirst("^[,.] ?", ""));
		if (tip != null && !tip.isEmpty())
		{
			lines.add(text(brief(tip), SOFT, BODY_TEXT));
		}
		addBringing(lines, s.bring, MOST_TO_BRING, BODY_TEXT);
		if (s.gearPace && !clock(s).isEmpty())
		{
			lines.add(text("The time is with the gear you have now.", SOFT, BODY_TEXT));
		}
	}

	/** What an ironman still has to get for a quest. Things that he has are left out already. */
	private static void addBringing(JPanel lines, List<String> bring, int most, int width)
	{
		if (bring.isEmpty())
		{
			return;
		}
		lines.add(text("Get these for the quest:", Color.WHITE, width));
		bring.stream().limit(most).forEach(item -> lines.add(signed(Look.DOT, item, SOFT, width)));
		if (bring.size() > most)
		{
			lines.add(text("and " + (bring.size() - most) + " more. Click on the name to see them.", SOFT, width));
		}
	}

	private JPanel buttons(Suggestion s)
	{
		final JPanel all = Look.column(4);
		if (hasGear(s.source))
		{
			all.add(Look.button(gearLabel(s.source), "Your best setup for this", () -> showGear(s.source)));
		}
		final JPanel row = new JPanel(new GridLayout(1, 0, 4, 0));
		row.setOpaque(false);
		if (s.map != null)
		{
			row.add(mapButton("Map", s));
		}
		row.add(Look.button("Wiki", "Open on the OSRS Wiki", () -> openWiki(s.wiki)));
		row.add(goalButton(s.key, "Goal"));
		row.add(Look.button("Hide", hideTip(s), () -> actions.hide(s)));
		all.add(row);
		addMarked(all, s.map, BODY_TEXT);
		return all;
	}

	/** How many of something the player has, with a bar that is green when it is enough. */
	private static JPanel amount(String name, int have, double all)
	{
		final JPanel lines = Look.column(3);
		lines.add(Look.sides(Look.small(name, Color.WHITE), Look.small(Advisor.number(have) + " / " + Advisor.number(all), Color.WHITE)));
		lines.add(Look.bar(have / all, have >= all ? GOOD : Look.PLAIN, 2));
		return lines;
	}

	private static JLabel signed(Icon sign, String text, Color color, int width)
	{
		final JLabel label = text(text, color, width - 11);
		label.setIcon(sign);
		label.setIconTextGap(5);
		label.setVerticalAlignment(SwingConstants.TOP);
		label.setVerticalTextPosition(SwingConstants.TOP);
		return label;
	}

	/** The time on a card, with "~" for an estimate, or an empty text when it says nothing. */
	private String clock(Suggestion s)
	{
		return s.waiting != null || modeBox.getSelectedItem() == Mode.QUICK ? "" : (s.ownPace || s.wikiPace ? "" : "~") + shortTime(s.hours);
	}

	/** Such as "1h 10m". */
	static String shortTime(double hours)
	{
		return time(hours).replace("about ", "").replaceAll(" hours?", "h").replaceAll(" min(utes?)?", "m");
	}

	/** The parts of "Now: this. Then: that", each of them a step. */
	static List<String> steps(String where)
	{
		final String[] steps = where.split("(?<=\\.) Then: ");
		return steps.length == 1 ? Collections.singletonList(where)
			: Arrays.stream(steps).map(step -> capital(step.replaceFirst("^Now: ", ""))).collect(Collectors.toList());
	}

	/** Shorter, for on a card: "~" for what is an estimate, and nothing for what comes from the wiki. */
	static String brief(String text)
	{
		return text.replaceAll("about ((?:(?!about)[^.:])*?) \\(estimate\\)", "~$1").replaceAll("about ((?:(?!about)[^.:])*?) \\(wiki\\)", "$1")
			.replaceAll("(\\d+k XP per hour[^.:(]*) \\(estimate\\)", "~$1").replaceAll("about (~?\\d+k XP per hour)", "$1").replace("~~", "~").replaceAll(" \\((you have [\\d,]+)\\)", ", $1").replaceAll("(\\d) minutes?\\b", "$1 min");
	}

	static String capital(String text)
	{
		return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
	}

	/** What the item behind a goal does, or an empty text. */
	private String does(Suggestion s)
	{
		final CoachData.Effect effect = s.icon > 0 ? effects.of(s.title.replaceFirst(" \\(\\d+/\\d+\\)$", "")) : null;
		if (effect == null)
		{
			return "";
		}
		return effect.passive == null ? effect.special : effect.special == null ? effect.passive : effect.passive + " " + effect.special;
	}

	private static String hideTip(Suggestion s)
	{
		return s.level > 0 ? "Hide until level " + s.level
			: s.type == Suggestion.Type.DIARY ? "Do not want it. This hides the harder diaries of this region too" : "Already have it, or do not want it";
	}

	private JPopupMenu menu(Suggestion s)
	{
		final JPopupMenu menu = new JPopupMenu();
		if (state.isGoal(s.key) || full() == null)
		{
			addItem(menu, state.isGoal(s.key) ? "Unset goal" : "Set as goal", () -> actions.pin(s.key));
		}
		if (hasGear(s.source))
		{
			addItem(menu, gearLabel(s.source), () -> showGear(s.source));
		}
		if (s.map != null)
		{
			final boolean shown = s.map.equals(marked);
			addItem(menu, shown ? "Take off the world map" : "Show on world map", () ->
			{
				// What it did is in the card.
				opened = shown ? opened : s.key;
				actions.showOnMap(s);
			});
		}
		addItem(menu, "Open on the OSRS Wiki", () -> openWiki(s.wiki));
		addItem(menu, "Hide", () -> actions.hide(s));
		addItem(menu, "Report wrong info", () -> report(s.title, s.where + " " + s.why));
		return menu;
	}

	private static void addItem(JPopupMenu menu, String name, Runnable action)
	{
		final JMenuItem item = new JMenuItem(name);
		item.addActionListener(e -> action.run());
		menu.add(item);
	}

	private boolean hasGear(String source)
	{
		return places.stream().anyMatch(place -> place.source.id.equals(source));
	}

	private String gearLabel(String source)
	{
		return data.place(source).outfit == null ? "Best gear" : "What to bring";
	}

	/** What to wear and bring to a minigame, with the same button to show it in the bank. */
	private void fillMinigame(CoachData.Source source)
	{
		final OutfitAdvisor outfit = new OutfitAdvisor(state, source);
		final InventoryAdvisor.Plan plan = new InventoryAdvisor(data, state, source, null, outfit.setup).minigame();
		final JPanel card = Look.card();
		if (!GearAdvisor.worn(outfit.setup).isEmpty())
		{
			content.add(Look.section(OWNED, "click on an item"));
			card.add(wearing(outfit.setup, null, Collections.emptyList(), null, item -> new ArrayList<>(), null));
		}
		else
		{
			card.setBorder(BorderFactory.createEmptyBorder(7, 0, 0, 0));
		}
		card.add(placeButtons(source, outfit.setup, plan));
		content.add(card);
		addBring(source, plan);
		final List<JLabel> tips = new ArrayList<>();
		if (!outfit.missing.isEmpty())
		{
			tips.add(tip("Would also help: " + String.join(", ", outfit.missing) + ".", Look.PLAIN));
		}
		addTips(source, plan, tips);
		addAchievements(source);
	}

	private void addReadiness(Readiness readiness)
	{
		if (readiness == null)
		{
			return;
		}
		content.add(Look.section("Can you do it?", ""));
		final JPanel body = body();
		final Color color = readiness.verdict == Readiness.Verdict.READY ? GOOD : readiness.verdict == Readiness.Verdict.NOT_YET ? BAD : WARN;
		body.add(Look.label(readiness.verdict.text, FontManager.getRunescapeBoldFont(), color));
		readiness.reasons.forEach(reason -> body.add(text(reason, Look.PLAIN, BODY_TEXT)));
		body.add(text("Based on your gear and levels.", SOFT, BODY_TEXT));
		final JPanel card = Look.card();
		card.add(body);
		content.add(card);
	}

	/** Many players take this for the best gear in the game, so it says plainly that it is about their own. */
	private void addOwned(boolean start, Set<String> changed)
	{
		content.add(Look.section(OWNED, "click to change"));
		content.add(text((start ? "Wear this at the start. It is only" : "Only") + " from what you have now. Better items to aim for are at Upgrades.", Look.PLAIN, FULL_TEXT));
		if (state.bankKnown && !state.bankOpened)
		{
			content.add(text("This is your bank from last time. Open it once to refresh it.", WARN, FULL_TEXT));
		}
		final int count = state.pins.count(changed);
		if (count > 0)
		{
			content.add(signed(Look.PIN, "You changed " + count + (count == 1 ? " thing" : " things") + " here yourself.", Look.ORANGE, FULL_TEXT));
			content.add(Look.button("Undo all my changes here", "The plugin chooses everything again", () -> change(pins -> pins.clear(changed))));
		}
	}

	private void fillGear()
	{
		if (picking)
		{
			addPlaces();
			return;
		}
		final CoachData.Source source = place.source;
		final boolean closed = addNotYet(source);
		if (source.outfit != null)
		{
			fillMinigame(source);
			return;
		}
		if (source.run != null)
		{
			fillRun(source);
			return;
		}
		final List<StyleAdvisor.Option> options = StyleAdvisor.compare(state, source);
		// A style with a weapon that the player chose himself is the one he wants to see.
		final List<StyleAdvisor.Option> own = options.stream().filter(option -> option.setup != null && option.setup.pinned.contains(Equip.WEAPON)).collect(Collectors.toList());
		final StyleAdvisor.Option shown = options.stream()
			.filter(option -> option.choice == chosen && option.setup != null).findFirst().orElse(StyleAdvisor.first(own.isEmpty() ? options : own));
		addStyles(options, shown);
		if (source.unit == null)
		{
			content.add(text(weakness(source.target), SOFT, FULL_TEXT));
		}
		final List<JLabel> tips = new ArrayList<>();
		if (shown == null)
		{
			content.add(text("You have no suitable weapon for this boss yet.", WARN, FULL_TEXT));
			addRoute(source);
			addTips(source, null, tips);
			return;
		}
		if (!closed && source.group.equals(BOSSES))
		{
			addReadiness(Readiness.of(source, shown, state));
		}
		final GearAdvisor gear = new GearAdvisor(state, source, shown.choice);
		final GearAdvisor.Setup setup = gear.best(state.gear);
		final SpecialAdvisor.Plan specials = specials(gear, source, shown.choice, setup);
		final InventoryAdvisor.Plan plan = source.kit == null ? null : inventory(gear, source, shown.choice, setup);

		final JPanel side = Look.column(5);
		side.add(Look.small("Attack with", SOFT));
		side.add(strong(setup.spell == null ? setup.style.toString() : setup.spell));
		final List<Equip> others = new ArrayList<>();
		if (specials != null)
		{
			side.add(Look.small("Open with", SOFT));
			for (int i = 0; i < specials.weapons.size(); i++)
			{
				others.add(specials.weapons.get(i));
				side.add(special(specials.weapons.get(i), specials.times.get(i) + "x"));
			}
			final JLabel gain = Look.small(String.format(Locale.ENGLISH, "+%.0f damage", specials.gain), GOOD);
			gain.setToolTipText("What this is worth with full energy, in this order");
			side.add(gain);
		}
		addOwned(false, Collections.singleton(source.id));
		final CoachData.MustWear missing = gear.missing(setup);
		final JPanel card = Look.card();
		card.add(wearing(setup, missing, others, side, item ->
		{
			final List<JLabel> lines = new ArrayList<>();
			if (others.contains(item))
			{
				lines.add(text(effects.of(item.key).special, SOFT, BODY_TEXT));
			}
			if (Arrays.asList(setup.worn).contains(item))
			{
				final String passive = effects.passive(item, setup, source.target);
				final String here = GearAdvisor.noteFor(source.target, item);
				if (passive != null)
				{
					lines.add(text(passive, SOFT, BODY_TEXT));
				}
				if (here != null)
				{
					lines.add(text(here, GOOD, BODY_TEXT));
				}
			}
			return lines;
		}, (body, slot, item) -> addChanges(body, slot, source, shown.choice, gear, setup, specials)));
		card.add(placeButtons(source, setup, plan));
		addNextBest(card, gear, setup);
		content.add(card);
		addBring(source, plan);

		if (setup.spell != null)
		{
			tips.add(tip("Check that you have the runes for " + setup.spell + "."
				+ (shown.choice == GearAdvisor.Choice.BARRAGE ? " Counted for " + gear.barrageTargets() + " targets at once." : ""), WARN));
		}
		if (missing != null)
		{
			tips.add(0, tip(gear.lacks(setup), BAD));
		}
		addWeight(source.target, setup, tips);
		addGod(source.target.god, setup, gear, tips);
		final boolean helmet = GearAdvisor.isTaskHelmet(setup.worn[Equip.HEAD]);
		if ((source.assumeTask || "Slayer".equals(source.group)) && !source.isFor(state.slayerTask) && helmet)
		{
			tips.add(tip("This is for on a Slayer task. Without one, the helmet does no extra damage.", Look.PLAIN));
		}
		else if (source.tasks != null && !source.taskOnly && !source.assumeTask && !source.isFor(state.slayerTask)
			&& gear.wearable(state.gear).stream().anyMatch(item -> GearAdvisor.helpsOnTask(item, setup)))
		{
			tips.add(tip("When this counts for your Slayer task, " + (GearAdvisor.helpsOnTask(setup.worn[Equip.HEAD], setup) ? "your helmet here does more damage."
				: "wear your slayer helmet or black mask here for more damage."), Look.PLAIN));
		}
		if (setup.careful)
		{
			tips.add(tip("Only " + GearAdvisor.KEPT + " of these are expensive, because you keep " + GearAdvisor.KEPT + " items when you die in the Wilderness. Your better gear stays in the bank.", Look.PLAIN));
		}
		// An item that does a little less damage, but has another reason to bring it here.
		final Set<String> shownNotes = GearAdvisor.worn(setup).stream().map(item -> GearAdvisor.noteFor(source.target, item)).collect(Collectors.toSet());
		for (Equip item : gear.wearable(state.gear))
		{
			final String here = GearAdvisor.noteFor(source.target, item);
			final Equip weapon = setup.worn[Equip.WEAPON];
			if (here != null && !(item.slot == Equip.SHIELD && weapon.twoHanded) && setup.style.melee() && shownNotes.add(here))
			{
				tips.add(tip("Option: " + item.name + ". " + here, Look.PLAIN));
			}
		}
		for (ItemEffects.Match combo : effects.combos(setup, gear.wearable(state.gear), specials != null))
		{
			tips.add(tip(combo.text + (combo.missing == null ? "" : " Still needed: " + combo.missing + "."), combo.missing != null ? WARN : combo.worn ? GOOD : Look.PLAIN));
		}
		addTips(source, plan, tips);
		addUpgrades(gear, setup, source.id + shown.choice);
		addAchievements(source);
		content.add(text("Counts your levels, your best prayer, a potion that you have or can make, set effects and special attacks. Percentages are faster kills on average.", SOFT, FULL_TEXT));
	}

	/** The places to choose from: those of the group, or everything with what the player typed in its name. */
	private void addPlaces()
	{
		final String words = letters(placeField.getText().trim());
		final boolean typed = !placeField.getText().equals(place.toString());
		final List<Place> all = places.stream()
			.filter(other -> typed ? letters(other.toString()).contains(words) || letters(other.source.name).contains(words) : other.source.group.equals(place.source.group))
			.sorted(Comparator.comparing((Place other) -> typed && !letters(other.toString()).startsWith(words))).collect(Collectors.toList());
		final List<Place> favourites = typed ? Collections.emptyList() : places.stream().filter(other -> state.pins.favourites().contains(other.source.id)).collect(Collectors.toList());
		if (!favourites.isEmpty())
		{
			content.add(Look.section("Favourites", ""));
			addPlaces(favourites, true);
		}
		content.add(Look.section(typed ? "Found" : place.source.group, ""));
		if (all.isEmpty())
		{
			content.add(text("Nothing found.", SOFT, FULL_TEXT));
		}
		else if (!typed && favourites.isEmpty())
		{
			content.add(text("Click on the star of a place to keep it at the top here.", SOFT, FULL_TEXT));
		}
		addPlaces(all, typed);
	}

	private void addPlaces(List<Place> all, boolean groups)
	{
		final JPanel list = Look.column(0);
		for (Place other : all)
		{
			final JButton link = Look.link(other.toString(), null, () -> pick(other));
			link.setForeground(other == place ? Look.ORANGE : Look.PLAIN);
			list.add(Look.sides(link, groups ? Look.small(other.source.group, SOFT) : null));
		}
		content.add(list);
	}

	/** Without apostrophes and such, so that "phosanis" and "kril" are found too. */
	private static String letters(String name)
	{
		return name.toLowerCase().replaceAll("[^a-z0-9 ]", "");
	}

	private void pick(Place other)
	{
		place = other;
		chosen = null;
		piece = 0;
		bringing = null;
		folds.removeAll(Arrays.asList(INSTEAD, SPECIALS, EVERYTHING, ADD));
		picking = false;
		// The name in the field is not something the player typed, although the field can still have the focus.
		filling = true;
		placeField.setText(other.toString());
		filling = false;
		placeField.setCaretPosition(0);
		groupBox.setSelectedItem(other.source.group);
		rebuild();
		// The list is often longer than the page that takes its place.
		getScrollPane().getVerticalScrollBar().setValue(0);
	}

	private static JLabel strong(String text)
	{
		final JLabel label = Look.label(text, FontManager.getRunescapeBoldFont(), Color.WHITE);
		if (label.getPreferredSize().width <= SIDE_WIDTH)
		{
			return label;
		}
		final JLabel small = text(text, Color.WHITE, SIDE_TEXT);
		small.setFont(FontManager.getRunescapeSmallFont());
		return small;
	}

	private JPanel special(Equip weapon, String times)
	{
		final JPanel line = Look.sides(Look.small(times, Look.PLAIN), null);
		line.add(slot(weapon, weapon.id == piece, true, false), BorderLayout.WEST);
		return line;
	}

	private JLabel slot(Equip item, boolean open, boolean more, boolean pinned)
	{
		final JLabel slot = Look.slot(open, more, pinned);
		if (item != null)
		{
			itemManager.getImage(item.id).addTo(slot);
			slot.setToolTipText(item.name);
			Look.click(slot, () ->
			{
				piece = item.id;
				rebuild();
			});
		}
		return slot;
	}

	/** Tells whether everything worn is heavy enough, at monsters where that matters. */
	private void addWeight(CoachData.Target target, GearAdvisor.Setup setup, List<JLabel> tips)
	{
		if (target.minWeight > 0)
		{
			final int weight = (int) GearAdvisor.weight(setup);
			final boolean enough = GearAdvisor.weight(setup) >= target.minWeight;
			tips.add(tip(enough ? "This gear weighs " + weight + " kg together. It has to be " + target.minWeight + " kg or more here, so that counts before damage."
				: "This gear weighs only " + weight + " kg together, and you own nothing heavier. You need " + target.minWeight + " kg here.", enough ? GOOD : BAD));
		}
	}

	private void addGod(CoachData.God god, GearAdvisor.Setup setup, GearAdvisor gear, List<JLabel> tips)
	{
		if (god == null)
		{
			return;
		}
		final Equip worn = GearAdvisor.worn(setup).stream().filter(item -> god.items.contains(item.id)).findFirst().orElse(null);
		final Equip own = worn != null ? worn : gear.wearable(state.gear).stream().filter(item -> god.items.contains(item.id)).findFirst().orElse(null);
		final String followers = "the followers of " + god.name + " in the dungeon leave you alone.";
		tips.add(worn != null ? tip("With your " + worn.name + " on, " + followers, GOOD)
			: own != null ? tip("Take your " + own.name + " along for the way there: with it on, " + followers, Look.PLAIN)
			: tip("You own nothing of " + god.name + " to wear. With one item of " + god.name + " on, " + followers, WARN));
	}

	/** What to wear, laid out like in the game, with something next to it. A click on an item tells more about it. An item that is still missing has a red border. */
	private JPanel wearing(GearAdvisor.Setup setup, CoachData.MustWear missing, List<Equip> others, JPanel side, Function<Equip, List<JLabel>> about, Changes changes)
	{
		final List<Equip> all = new ArrayList<>(GearAdvisor.worn(setup));
		all.addAll(others);
		final Map<Equip, List<JLabel>> lines = new LinkedHashMap<>();
		all.forEach(item -> lines.computeIfAbsent(item, about));
		// An empty slot can be clicked on as well, to put something there.
		final int empty = changes != null && piece < 0 && setup.worn[-1 - piece] == null ? -1 - piece : -1;
		final Equip open = empty >= 0 ? null : all.stream().filter(item -> item.id == piece).findFirst()
			.orElse(all.stream().filter(item -> !lines.get(item).isEmpty()).findFirst().orElse(all.get(0)));
		final JPanel grid = new JPanel(new GridLayout(0, 3, 3, 3));
		grid.setOpaque(false);
		for (int number : WORN)
		{
			final Equip item = number < 0 ? null : setup.worn[number];
			final JLabel slot = number < 0 ? new JLabel() : slot(item, item == null ? number == empty : item == open, item != null && !lines.get(item).isEmpty(), setup.pinned.contains(number));
			if (number >= 0 && item == null && changes != null && (missing == null || missing.slot != number))
			{
				slot.setToolTipText("Empty");
				Look.click(slot, () ->
				{
					piece = -1 - number;
					rebuild();
				});
			}
			if (missing != null && missing.slot == number)
			{
				itemManager.getImage(missing.icon).addTo(slot);
				slot.setBorder(BorderFactory.createLineBorder(BAD));
				slot.setToolTipText("You need this here");
			}
			grid.add(slot);
		}
		final JPanel both = new JPanel(new BorderLayout(9, 0));
		both.setOpaque(false);
		both.add(grid, BorderLayout.WEST);
		if (side != null)
		{
			final JPanel top = new JPanel(new BorderLayout());
			top.setOpaque(false);
			top.add(side, BorderLayout.NORTH);
			both.add(top, BorderLayout.CENTER);
		}
		final JPanel body = body();
		body.add(both);
		if (lines.values().stream().anyMatch(text -> !text.isEmpty()))
		{
			body.add(signed(Look.dot(Look.ORANGE), "An orange dot means there is more to read: click on it.", SOFT, BODY_TEXT));
		}
		final JLabel name = text(open == null ? "Empty" : open.name, Color.WHITE, BODY_TEXT);
		name.setFont(FontManager.getRunescapeFont());
		body.add(name);
		if (open != null)
		{
			lines.get(open).forEach(body::add);
		}
		if (changes != null)
		{
			changes.add(body, open == null ? empty : Arrays.asList(setup.worn).contains(open) ? open.slot : Pins.SPECIAL, open);
		}
		addKept(body, all);
		return body;
	}

	/** Under an item: what the player chose himself, and what he can have instead. The item is null for an empty slot. */
	private interface Changes
	{
		void add(JPanel body, int slot, Equip item);
	}

	private void change(Consumer<Pins> change)
	{
		folds.remove(INSTEAD);
		folds.remove(SPECIALS);
		folds.remove(EVERYTHING);
		actions.change(change);
	}

	private void favourite()
	{
		final String id = place.source.id;
		actions.change(pins -> pins.favourite(id));
	}

	private void addChanges(JPanel body, int slot, CoachData.Source source, GearAdvisor.Choice style, GearAdvisor gear, GearAdvisor.Setup setup, SpecialAdvisor.Plan specials)
	{
		if (slot != Pins.SPECIAL)
		{
			final String wanted = state.pins.gear(source.id, style.name()).get(slot);
			if (wanted != null)
			{
				final GearAdvisor.Setup free = gear.with(slot, null).best(state.gear);
				body.add(signed(Look.PIN, setup.pinned.contains(slot) ? price(free, setup, slot) : "You chose your " + wanted + " here, but that does not work now.", Look.ORANGE, BODY_TEXT));
				body.add(Look.button("Let the plugin choose", "Goes back to what the plugin would take", () ->
				{
					chosen = style;
					piece = free == null || free.worn[slot] == null ? -1 - slot : free.worn[slot].id;
					change(pins -> pins.setGear(source.id, style.name(), slot, null));
				}));
			}
			body.add(fold("Use something else", INSTEAD, ""));
			if (open(INSTEAD))
			{
				final List<Object> reasons = reasons(source.id + style + slot, Collections.emptySet());
				if (!reasons.equals(lastInsteadFor))
				{
					lastInstead = gear.instead(slot, setup, state.gear);
					lastInsteadFor = reasons;
				}
				final Equip now = setup.worn[slot];
				addList(body, lastInstead.stream().filter(other -> now == null || !Pins.name(other.worn[slot]).equals(Pins.name(now)))
					.map(other -> choice(other.worn[slot], other.dps / setup.dps - 1, () ->
					{
						chosen = style;
						piece = other.worn[slot].id;
						change(pins -> pins.wear(source.id, style.name(), slot, other));
					})).collect(Collectors.toList()));
			}
		}
		if (slot == Equip.WEAPON || slot == Pins.SPECIAL)
		{
			if (state.pins.specials(source.id, style.name()) != null)
			{
				body.add(signed(Look.PIN, "You chose the special attack here yourself.", Look.ORANGE, BODY_TEXT));
				body.add(Look.button("Let the plugin choose the special", "Goes back to what the plugin would take", () -> change(pins -> pins.setGear(source.id, style.name(), Pins.SPECIAL, null))));
			}
			body.add(fold("Use another special attack", SPECIALS, ""));
			if (open(SPECIALS))
			{
				final List<Equip> items = gear.wearable(state.gear);
				final List<String> now = specials == null ? Collections.emptyList() : specials.weapons.stream().map(Pins::name).collect(Collectors.toList());
				addList(body, new SpecialAdvisor(gear, effects, source.target, setup).each(items).stream().filter(plan -> now.size() != 1 || !now.contains(Pins.name(plan.weapons.get(0))))
					.map(plan -> row(plan.weapons.get(0), String.format(Locale.ENGLISH, "+%.0f", plan.gain), GOOD, () ->
					{
						chosen = style;
						piece = plan.weapons.get(0).id;
						change(pins -> pins.setSpecials(source.id, style.name(), plan.weapons));
					})).collect(Collectors.toList()));
			}
		}
	}

	/** What the choice of the player costs, next to what the plugin would take. */
	private static String price(GearAdvisor.Setup free, GearAdvisor.Setup now, int slot)
	{
		final Equip best = free == null ? null : free.worn[slot];
		final double less = free == null ? 0 : (1 - now.dps / free.dps) * 100;
		return "Your own choice. " + (best == now.worn[slot] ? "The plugin takes this as well." : less < SAME ? "It does as much damage as " + (best == null ? "nothing" : best.name) + "."
			: String.format(Locale.ENGLISH, "It does %.1f%% less damage than %s.", less, best == null ? "an empty slot" : best.name));
	}

	/** One thing to choose, with how much more or less damage it does as a share. */
	private JPanel choice(Equip item, double more, Runnable pick)
	{
		final double percent = more * 100;
		return row(item, Math.abs(percent) < SAME ? "same" : String.format(Locale.ENGLISH, "%+.1f%%", percent), Math.abs(percent) < SAME ? SOFT : percent > 0 ? GOOD : WARN, pick);
	}

	private static JPanel row(Equip item, String right, Color color, Runnable pick)
	{
		return Look.sides(Look.link(item.name, "Use " + item.name + " here from now on", pick), Look.small(right, color));
	}

	private void addList(JPanel body, List<JPanel> rows)
	{
		if (rows.isEmpty())
		{
			body.add(text("You have nothing else for this.", SOFT, BODY_TEXT));
			return;
		}
		body.add(text("Click on one to use that here from now on.", SOFT, BODY_TEXT));
		final JPanel list = Look.column(0);
		rows.stream().limit(open(EVERYTHING) ? rows.size() : FEW_ROWS).forEach(list::add);
		body.add(list);
		if (rows.size() > FEW_ROWS)
		{
			body.add(fold(open(EVERYTHING) ? "Show less" : "Show all " + rows.size(), EVERYTHING, ""));
		}
	}

	/** The same for a raid, where an item is for all fights that it is worn in. */
	private void addRunChanges(JPanel body, CoachData.Source source, RunAdvisor run, Equip item)
	{
		final List<RunAdvisor.Part> fights = item == null ? Collections.emptyList() : run.fightsWith(item);
		if (fights.isEmpty())
		{
			return;
		}
		final List<RunAdvisor.Part> own = fights.stream().filter(part -> part.full.pinned.contains(item.slot) && part.full.worn[item.slot] == item).collect(Collectors.toList());
		if (!own.isEmpty())
		{
			body.add(signed(Look.PIN, "Your own choice.", Look.ORANGE, BODY_TEXT));
			body.add(Look.button("Let the plugin choose", "Goes back to what the plugin would take", () -> change(pins -> own.forEach(part -> pins.setGear(part.place.id, part.choice.name(), item.slot, null)))));
		}
		body.add(fold("Use something else", INSTEAD, ""));
		if (!open(INSTEAD))
		{
			return;
		}
		final List<Object> reasons = reasons(source.id + item.id, Collections.emptySet());
		if (!reasons.equals(lastInsteadFor))
		{
			lastChanges = run.instead(item, run.parts.get(0).gear.wearable(state.gear));
			lastInsteadFor = reasons;
		}
		addList(body, lastChanges.stream().map(other -> choice(other.item, other.more, () ->
		{
			piece = other.item.id;
			change(pins -> other.setups.forEach((part, setup) -> pins.wear(part.place.id, part.choice.name(), item.slot, setup)));
		})).collect(Collectors.toList()));
		body.add(text("About how much more or less damage in the whole run. It replaces this in every fight where you wear it and where it works.", SOFT, BODY_TEXT));
	}

	private void addRunSpecials(JPanel body, CoachData.Source source, RunAdvisor run, Equip item)
	{
		if (state.pins.specials(source.id, Pins.RUN) != null)
		{
			body.add(signed(Look.PIN, "You chose the special attacks here yourself.", Look.ORANGE, BODY_TEXT));
			body.add(Look.button("Let the plugin choose", "Goes back to what the plugin would take", () -> change(pins -> pins.setGear(source.id, Pins.RUN, Pins.SPECIAL, null))));
		}
		body.add(fold("Use something else", INSTEAD, ""));
		if (!open(INSTEAD))
		{
			return;
		}
		final Set<String> now = run.specials.keySet().stream().map(Pins::name).collect(Collectors.toSet());
		addList(body, run.insteadSpecials(state, effects).stream().filter(other -> !now.contains(Pins.name(other.item)))
			.map(other -> row(other.item, String.format(Locale.ENGLISH, "+%.1f%%", other.more * 100), GOOD, () ->
			{
				piece = other.item.id;
				final List<Equip> all = run.specials.keySet().stream().map(weapon -> weapon == item ? other.item : weapon).collect(Collectors.toList());
				change(pins -> pins.setSpecials(source.id, Pins.RUN, all));
			})).collect(Collectors.toList()));
	}

	/** An item of a raid that opens with a click. */
	private JPanel openRow(Equip item, String line)
	{
		final JPanel row = itemRow(item.id, item.name, "", line, state.kept.get(item.id));
		Look.click(row, () ->
		{
			piece = item.id == piece ? 0 : item.id;
			rebuild();
		});
		return row;
	}

	/** What the player can do with what he clicked on in the inventory, what he left at home, and the way to add something. */
	private void addBringing(JPanel body, CoachData.Source source, InventoryAdvisor.Plan plan)
	{
		final Map<String, Integer> own = state.pins.bring(source.id);
		final List<InventoryAdvisor.Slot> same = plan.slots.stream().filter(slot -> slot.name.equals(bringing)).collect(Collectors.toList());
		if (!same.isEmpty())
		{
			final InventoryAdvisor.Slot slot = same.get(0);
			final String name = slot.food ? InventoryAdvisor.FOOD : slot.name;
			final int count = slot.food ? (int) plan.slots.stream().filter(other -> other.food).count() : same.size();
			final JLabel title = text(slot.name, Color.WHITE, BODY_TEXT);
			title.setFont(FontManager.getRunescapeFont());
			body.add(title);
			if (own.containsKey(name))
			{
				body.add(signed(Look.PIN, "You changed this yourself.", Look.ORANGE, BODY_TEXT));
				body.add(Look.button("Let the plugin choose", "Goes back to what the plugin would take", () -> change(pins -> pins.setCount(source.id, name, null))));
			}
			if (slot.gear && source.run != null)
			{
				body.add(text("Click on it at Switch to for something else.", SOFT, BODY_TEXT));
			}
			else
			{
				final JPanel row = new JPanel(new GridLayout(1, 0, 4, 0));
				row.setOpaque(false);
				if (!slot.gear && !slot.pile)
				{
					if (slot.more && (plan.slots.size() < InventoryAdvisor.SIZE || !slot.food && plan.slots.stream().anyMatch(other -> other.food)))
					{
						row.add(Look.button("+1", "Bring one more", () -> change(pins -> pins.setCount(source.id, name, count + 1))));
					}
					row.add(Look.button("-1", "Bring one less", () -> change(pins -> pins.setCount(source.id, name, count - 1))));
				}
				row.add(Look.button("None", "Leave this at home", () -> change(pins -> pins.setCount(source.id, name, 0))));
				body.add(row);
			}
		}
		final List<String> home = own.entrySet().stream().filter(e -> e.getValue() == 0).map(Map.Entry::getKey).collect(Collectors.toList());
		for (String name : home)
		{
			body.add(Look.sides(text("You leave at home: " + name, SOFT, BODY_TEXT - 40), Look.link("Undo", "Bring it again", () -> change(pins -> pins.setCount(source.id, name, null)))));
		}
		body.add(fold("Bring something else", ADD, ""));
		if (open(ADD))
		{
			body.add(bringField);
			body.add(bringFound);
			findToBring();
		}
	}

	/** What the player owns and can bring, for what he typed. */
	private void findToBring()
	{
		bringFound.removeAll();
		final String words = letters(bringField.getText().trim());
		if (words.length() < 2)
		{
			bringFound.add(text("Type the name of a potion, food, rune or weapon that you have.", SOFT, BODY_TEXT));
		}
		else if (state != null)
		{
			final String id = place.source.id;
			// The same item can be in more than one list, with or without its doses in the name.
			final Map<Integer, String> names = new LinkedHashMap<>();
			data.supplies.values().stream().flatMap(List::stream).filter(item -> state.owns(item.ids)).forEach(item -> names.putIfAbsent(item.ids.get(0), item.name));
			state.gear.forEach(item -> names.putIfAbsent(item.id, item.name));
			names.values().stream().distinct()
				.filter(name -> letters(name).contains(words)).sorted(Comparator.comparing((String name) -> !letters(name).startsWith(words)).thenComparing(name -> name)).limit(FEW_ROWS)
				.forEach(name -> bringFound.add(Look.link(name, "Always bring this here", () ->
				{
					bringField.setText("");
					bringing = name;
					folds.remove(ADD);
					change(pins -> pins.setCount(id, name, 1));
				})));
			if (bringFound.getComponentCount() == 0)
			{
				bringFound.add(text("You have nothing with that name.", SOFT, BODY_TEXT));
			}
		}
		bringFound.revalidate();
		bringFound.repaint();
	}

	/** Where items are that are not in the bank. */
	private void addKept(JPanel lines, Collection<Equip> items)
	{
		final Map<String, Set<String>> kept = new LinkedHashMap<>();
		items.stream().filter(item -> state.kept.get(item.id) != null).forEach(item -> kept.computeIfAbsent(state.kept.get(item.id), k -> new LinkedHashSet<>()).add(item.name));
		kept.forEach((where, names) -> lines.add(text("Last seen " + where + ": " + String.join(", ", names) + ".", WARN, BODY_TEXT)));
	}

	private JPanel placeButtons(CoachData.Source source, GearAdvisor.Setup setup, InventoryAdvisor.Plan plan)
	{
		final JPanel row = new JPanel(new GridLayout(1, 0, 4, 0));
		row.setOpaque(false);
		row.setBorder(BorderFactory.createEmptyBorder(0, 7, 7, 7));
		if (plan != null && source.label().equals(going))
		{
			if (!state.pins.equals(goingWith) && workingOn == null)
			{
				// The bank follows what the player changes in the meantime.
				goingWith = state.pins;
				actions.prepare(new Trip(source.label(), setup, plan, data.runes));
			}
			final JButton stop = Look.button("Stop showing", "Shows your whole bank again", () -> go(null));
			stop.setForeground(Look.ORANGE);
			row.add(stop);
		}
		else if (plan != null && state.account != Account.ULTIMATE)
		{
			row.add(Look.button("Show in bank", "Shows only this gear and inventory each time you open your bank, and warns you when you forget something",
				() -> go(new Trip(source.label(), setup, plan, data.runes))));
		}
		if (source.map != null)
		{
			row.add(routeButton("Route on map", source.name, source.map));
		}
		if (source.map == null || !source.map.equals(marked))
		{
			return row;
		}
		final JPanel all = Look.column(0);
		all.add(row);
		final JPanel line = Look.column(0);
		line.setBorder(BorderFactory.createEmptyBorder(0, 7, 7, 7));
		addMarked(line, source.map, BODY_TEXT);
		all.add(line);
		return all;
	}

	/** Only the way there, for when there is no gear to show. */
	private void addRoute(CoachData.Source source)
	{
		if (source.map != null)
		{
			content.add(routeButton("Route on map", source.name, source.map));
			addMarked(content, source.map, FULL_TEXT);
		}
	}

	private JButton routeButton(String name, String title, List<Integer> map)
	{
		final Suggestion to = new Suggestion();
		to.title = title;
		to.map = map;
		return mapButton(name, to);
	}

	/** Marks a place on the world map, or takes it off again. It only promises a route to who can get one. */
	private JButton mapButton(String name, Suggestion to)
	{
		final boolean shown = to.map.equals(marked);
		final boolean wide = name.endsWith(" map");
		final JButton button = Look.button(wide && shown ? "Hide on map" : routes || !name.startsWith("Route") ? name : wide ? "Show on map" : "Map",
			shown ? "Take it off the world map again" : routes ? "Mark it on the world map, with a route" : "Mark it on the world map. For a route you also need the Shortest Path plugin",
			() -> actions.showOnMap(to));
		if (shown)
		{
			button.setForeground(Look.ORANGE);
		}
		return button;
	}

	/** Says what the button did, because the mark itself is only on the world map. */
	private void addMarked(JPanel lines, List<Integer> map, int width)
	{
		if (map != null && map.equals(marked))
		{
			lines.add(text(routes ? "Shortest Path shows you the way now, and it is marked on your world map. Click again to remove it."
				: "It is marked on your world map now. For a route, install or turn on the Shortest Path plugin. It is free on the Plugin Hub.", routes ? GOOD : WARN, width));
		}
	}

	/**
	 * Choosing gear for a whole run takes a while, so it happens in the background and is kept until something changes.
	 * Until it is ready this gives the previous result for the same run, or null.
	 */
	private RunResult run(CoachData.Source source)
	{
		final Map<String, Equip> candidates = candidates();
		final List<Object> reasons = reasons(source.id, candidates.keySet());
		if (lastRun != null && reasons.equals(lastRun.reasons))
		{
			return lastRun;
		}
		if (!reasons.equals(workingOn))
		{
			workingOn = reasons;
			workOut(source, state, candidates, reasons);
		}
		return lastRun != null && lastRun.place.equals(source.id) ? lastRun : null;
	}

	private void workOut(CoachData.Source source, PlayerState account, Map<String, Equip> candidates, List<Object> reasons)
	{
		new SwingWorker<RunResult, Void>()
		{
			@Override
			protected RunResult doInBackground()
			{
				final ItemEffects own = new ItemEffects(data);
				final RunResult result = new RunResult();
				result.place = source.id;
				result.reasons = reasons;
				result.run = RunAdvisor.of(data, account, source, own);
				result.upgrades = result.run.start == null ? Collections.emptyList() : result.run.upgrades(account.gear, candidates, own);
				return result;
			}

			@Override
			protected void done()
			{
				if (workingOn != reasons)
				{
					// Something else was asked for in the meantime.
					return;
				}
				try
				{
					lastRun = get();
					workingOn = null;
				}
				catch (InterruptedException | ExecutionException e)
				{
					log.warn("Could not work out the gear for {}", source.id, e);
					return;
				}
				if (active)
				{
					rebuild();
				}
			}
		}.execute();
	}

	/**
	 * Gives the account its damage in every place, for the time that drops take. That takes a while, so it happens in the
	 * background, and the last ones are used until then. Without the bank there is no telling what the player has.
	 */
	private void findDamage()
	{
		if (!state.bankKnown || state.gear.isEmpty())
		{
			return;
		}
		final List<Object> reasons = reasons("", Collections.emptySet());
		state.damage.putAll(lastDamage);
		if (reasons.equals(lastDamageFor) || reasons.equals(damageFor))
		{
			return;
		}
		damageFor = reasons;
		final PlayerState account = state;
		new SwingWorker<Map<String, Double>, Void>()
		{
			@Override
			protected Map<String, Double> doInBackground()
			{
				return Damage.of(data, account);
			}

			@Override
			protected void done()
			{
				if (damageFor != reasons)
				{
					// Something changed in the meantime.
					return;
				}
				damageFor = null;
				lastDamageFor = reasons;
				try
				{
					lastDamage = get();
				}
				catch (InterruptedException | ExecutionException e)
				{
					log.warn("Could not work out the damage", e);
					return;
				}
				if (active && view == View.NOW)
				{
					rebuild();
				}
			}
		}.execute();
	}

	/** Everything that a choice of gear depends on. */
	private List<Object> reasons(String place, Set<String> candidates)
	{
		return List.of(place, state.gear.stream().map(item -> item.id).collect(Collectors.toSet()), new HashMap<>(state.levels),
			new HashSet<>(candidates), new HashSet<>(state.finishedQuests), new HashSet<>(state.varbits), String.valueOf(state.slayerTask), state.pins);
	}

	/** One set of gear and switches for a whole raid or all waves. */
	private void fillRun(CoachData.Source source)
	{
		final RunResult result = run(source);
		if (result == null)
		{
			content.add(text("Working out the best setup for the whole run...", SOFT, FULL_TEXT));
			addRoute(source);
			return;
		}
		if (workingOn != null)
		{
			content.add(text("Working out what changed...", SOFT, FULL_TEXT));
		}
		final RunAdvisor run = result.run;
		if (run.start == null)
		{
			content.add(text("You have no suitable weapons for this yet.", WARN, FULL_TEXT));
			addRoute(source);
			addTips(source, null, new ArrayList<>());
			return;
		}
		final Set<String> rooms = run.parts.stream().map(part -> part.place.id).collect(Collectors.toSet());
		rooms.add(source.id);
		addOwned(true, rooms);
		final InventoryAdvisor.Plan plan = new InventoryAdvisor(data, state, source, run.parts.get(0).choice, run.start).plan(run);
		final JPanel side = Look.column(5);
		side.add(Look.small("Does", SOFT));
		side.add(strong(String.format(Locale.ENGLISH, "%.0f%%", run.quality() * 100)));
		side.add(text("of the damage all your gear could do with unlimited space.", SOFT, SIDE_TEXT));
		final JPanel card = Look.card();
		card.add(wearing(run.start, null, Collections.emptyList(), side, item -> new ArrayList<>(), (body, slot, item) -> addRunChanges(body, source, run, item)));
		card.add(placeButtons(source, run.start, plan));
		content.add(card);

		if (!run.switches.isEmpty())
		{
			content.add(Look.section("Switch to", "click to change"));
			final JPanel list = Look.column(2);
			run.switches.forEach(item ->
			{
				list.add(openRow(item, "For " + run.uses(item) + "."));
				if (item.id == piece)
				{
					final JPanel body = body();
					addRunChanges(body, source, run, item);
					list.add(body);
				}
			});
			content.add(list);
		}
		if (!run.specials.isEmpty())
		{
			content.add(Look.section("Special attacks", "click to change"));
			final JPanel list = Look.column(2);
			run.specials.forEach((item, where) ->
			{
				list.add(openRow(item, "At " + where + "."));
				if (item.id == piece)
				{
					final JPanel body = body();
					addRunSpecials(body, source, run, item);
					list.add(body);
				}
			});
			content.add(list);
		}
		addBring(source, plan);
		final List<JLabel> tips = new ArrayList<>();
		if (!run.without.isEmpty())
		{
			tips.add(tip("You have no good weapon yet for: " + String.join(", ", run.without) + ".", WARN));
		}
		final String lowered = run.parts.stream().filter(part -> part.now != null && part.choice != GearAdvisor.Choice.BARRAGE && !part.fight.noSpecial && part.gear.isLowered()).map(part -> part.fight.name).distinct().collect(Collectors.joining(", "));
		if (!lowered.isEmpty())
		{
			tips.add(tip("Lower the Defence first with your special attacks at " + lowered + ". Your weapon there is chosen for that.", Look.PLAIN));
		}
		addTips(source, plan, tips);
		addFights(source, run);
		// Upgrades for the longest fights, counted for the share of the run they help in.
		lastUpgrades = result.upgrades;
		lastUpgradesFor = null;
		showUpgrades(true);
		addAchievements(source);
	}

	/** What to wear in every fight, as the difference with the start. */
	private void addFights(CoachData.Source source, RunAdvisor run)
	{
		content.add(Look.section("Waves".equals(source.group) ? "Wave by wave" : "Room by room", ""));
		final JPanel list = Look.column(2);
		final List<Equip> start = GearAdvisor.worn(run.start);
		for (RunAdvisor.Part part : run.parts)
		{
			if (part.now == null)
			{
				continue;
			}
			final Equip weapon = part.now.worn[Equip.WEAPON];
			final String change = GearAdvisor.worn(part.now).stream().filter(item -> item != weapon && !start.contains(item))
				.map(item -> item.name).collect(Collectors.joining(", "));
			list.add(itemRow(weapon.id, part.fight.name, part.choice.toString(), weapon.name + (part.now.spell == null ? "" : ", " + part.now.spell) + ".",
				change.isEmpty() ? null : "with: " + change));
		}
		content.add(list);
	}

	/** An item with a line about it, and one more in another colour or null. */
	private JPanel itemRow(int id, String name, String right, String line, String more)
	{
		final JPanel names = Look.column(3);
		final JLabel title = text(name, Color.WHITE, right.isEmpty() ? ITEM_TEXT : ROW_TEXT);
		title.setFont(FontManager.getRunescapeFont());
		final JLabel corner = Look.small(right, Look.PLAIN);
		corner.setVerticalAlignment(SwingConstants.TOP);
		corner.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
		names.add(right.isEmpty() ? title : Look.sides(title, corner));
		names.add(text(line, SOFT, ITEM_TEXT));
		if (more != null)
		{
			names.add(text(more.startsWith("with: ") ? capital(more) + "." : "Last seen " + more + ".", more.startsWith("with: ") ? Look.PLAIN : WARN, ITEM_TEXT));
		}
		return itemRow(id, names);
	}

	private JPanel itemRow(int id, JPanel names)
	{
		final JPanel row = Look.sides(names, null);
		row.add(icon(id, null), BorderLayout.WEST);
		row.setOpaque(true);
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(BorderFactory.createEmptyBorder(4, 0, 5, 7));
		return row;
	}

	private void go(Trip trip)
	{
		going = trip == null ? null : trip.place;
		goingWith = state.pins;
		actions.prepare(trip);
		rebuild();
	}

	/** What goes in the inventory, with the same things together, and what is missing under it. */
	private void addBring(CoachData.Source source, InventoryAdvisor.Plan plan)
	{
		if (plan == null)
		{
			return;
		}
		content.add(Look.section("Bring: " + plan.slots.size() + " of " + InventoryAdvisor.SIZE, "click to change"));
		final Map<String, List<InventoryAdvisor.Slot>> kinds = new LinkedHashMap<>();
		plan.slots.forEach(slot -> kinds.computeIfAbsent(slot.icon + " " + slot.owned, k -> new ArrayList<>()).add(slot));
		final JPanel grid = new JPanel(new GridLayout(0, 5, 2, 2));
		grid.setOpaque(false);
		final Map<String, Set<String>> stored = new LinkedHashMap<>();
		for (List<InventoryAdvisor.Slot> kind : kinds.values())
		{
			final InventoryAdvisor.Slot slot = kind.get(0);
			final int count = kind.stream().mapToInt(same -> same.quantity).sum();
			final JLabel cell = Look.slot(slot.name.equals(bringing), false, state.pins.bring(source.id).containsKey(slot.food ? InventoryAdvisor.FOOD : slot.name));
			Look.click(cell, () ->
			{
				bringing = slot.name.equals(bringing) ? null : slot.name;
				rebuild();
			});
			itemManager.getImage(slot.icon, count, count > 1).addTo(cell);
			final String place = state.kept.get(slot.bankId);
			cell.setToolTipText("<html>" + (count > 1 ? Advisor.number(count) + " x " : "") + slot.name + "<br>" + slot.why
				+ (!slot.owned ? "<br>You do not have this" : place == null ? "" : "<br>Last seen " + place) + "</html>");
			if (slot.owned && place != null)
			{
				stored.computeIfAbsent(place, k -> new LinkedHashSet<>()).add(slot.name);
			}
			if (!slot.owned)
			{
				cell.setBorder(BorderFactory.createLineBorder(BAD));
			}
			grid.add(cell);
		}
		final JPanel body = body();
		if (grid.getComponentCount() > 0)
		{
			body.add(grid);
		}
		if (plan.nothingFound)
		{
			body.add(text(state.account == Account.ULTIMATE ? "You have none of this with you." : "Open your bank once, so your items are counted.", WARN, BODY_TEXT));
		}
		else if (!plan.missing.isEmpty())
		{
			body.add(text("Missing: " + String.join(", ", plan.missing) + ".", WARN, BODY_TEXT));
		}
		stored.forEach((place, names) -> body.add(text("Last seen " + place + ": " + String.join(", ", names) + ".", WARN, BODY_TEXT)));
		addTrips(body, plan, BODY_TEXT);
		addBringing(body, source, plan);
		{
			final JPanel card = Look.card();
			card.add(body);
			content.add(card);
		}
	}

	private static JLabel tip(String text, Color color)
	{
		return signed(Look.dot(color), text, color, BODY_TEXT);
	}

	/** Says at the top what the player still needs to get in here, so he does not go for nothing. */
	private boolean addNotYet(CoachData.Source source)
	{
		final List<JLabel> lines = new ArrayList<>();
		Advisor.orEmpty(source.skills).entrySet().stream().filter(e -> state.level(e.getKey()) < e.getValue())
			.forEach(e -> lines.add(signed(Look.CROSS, "You need " + e.getValue() + " " + Advisor.skillName(e.getKey()) + ", you have " + state.level(e.getKey()) + ".", BAD, BODY_TEXT)));
		final QuestLog log = new QuestLog(data, state);
		for (String quest : Advisor.orEmpty(source.quests))
		{
			final boolean start = Advisor.orEmpty(source.started).contains(quest);
			if (!log.finished(quest) && !(start && log.isStarted(quest)))
			{
				final String levels = log.skills(quest).entrySet().stream().filter(e -> state.level(e.getKey()) < e.getValue())
					.filter(e -> Advisor.orEmpty(source.skills).getOrDefault(e.getKey(), 0) < e.getValue()).map(e -> e.getValue() + " " + Advisor.skillName(e.getKey())).collect(Collectors.joining(", "));
				lines.add(signed(Look.CROSS, (start ? "First start " : "First finish ") + log.name(quest) + (levels.isEmpty() ? "." : ". That takes " + levels + "."), BAD, BODY_TEXT));
			}
		}
		if (source.isLocked(state))
		{
			lines.add(signed(Look.CROSS, source.unlock.name + ". " + source.unlock.text(state), WARN, BODY_TEXT));
		}
		if (lines.isEmpty())
		{
			return false;
		}
		content.add(Look.section("Not yet", ""));
		final JPanel body = body();
		lines.forEach(body::add);
		final JPanel card = Look.card();
		card.add(body);
		content.add(card);
		return true;
	}

	/** Everything to know about a place, after what is there already. */
	private void addTips(CoachData.Source source, InventoryAdvisor.Plan plan, List<JLabel> tips)
	{
		final List<JLabel> all = new ArrayList<>();
		final String risk = Advisor.risk(source.death, state);
		if (risk != null)
		{
			all.add(tip(risk, state.account.risks(source.death == CoachData.Death.SAFE) ? BAD : GOOD));
		}
		if (source.target != null && source.target.note != null)
		{
			// That it is in the Wilderness stands out, and the rest of the note is a tip like the others.
			final boolean wild = source.target.throughWilderness || source.target.note.startsWith("In the Wilderness");
			final String[] note = wild ? source.target.note.split("(?<=\\.) ", 2) : new String[]{source.target.note};
			all.add(tip(note[0], wild ? WARN : Look.PLAIN));
			if (note.length > 1)
			{
				all.add(tip(note[1], Look.PLAIN));
			}
		}
		all.addAll(tips);
		if (plan != null)
		{
			plan.switches.forEach(line -> all.add(tip(line, Look.PLAIN)));
			if (source.kit.note != null)
			{
				Arrays.stream(source.kit.note.split("\n")).forEach(line -> all.add(tip(line, Look.PLAIN)));
			}
			if (plan.slots.size() < InventoryAdvisor.SIZE && (source.kit.note == null || !source.kit.note.contains("other slots")))
			{
				all.add(tip("The empty slots are for loot, or more of the same.", Look.PLAIN));
			}
		}
		if (all.isEmpty())
		{
			return;
		}
		content.add(Look.section("Good to know", ""));
		final JPanel body = body();
		all.forEach(body::add);
		final JPanel card = Look.card();
		card.add(body);
		content.add(card);
	}

	/** The lowest defence for melee, and the element it is weak to. */
	private static String weakness(CoachData.Target target)
	{
		final int lowest = Math.min(target.stab, Math.min(target.slash, target.crush));
		final List<String> weak = new ArrayList<>();
		if (target.stab == lowest)
		{
			weak.add("stab");
		}
		if (target.slash == lowest)
		{
			weak.add("slash");
		}
		if (target.crush == lowest)
		{
			weak.add("crush");
		}
		return "Lowest melee defence: " + (weak.size() == 3 ? "all the same" : String.join(" and ", weak)) + "."
			+ (target.element == null ? "" : " Weak to " + ("air".equals(target.element) ? "wind" : target.element) + " spells (" + target.severity + "%).")
			+ "<br>Defence bonus: stab " + target.stab + ", slash " + target.slash + ", crush " + target.crush
			+ ", ranged " + target.standard + ", magic " + target.magicBonus + ".";
	}

	/** A line that opens with a click, at the bottom of a card or by itself. */
	private JPanel fold(String name, String key, String right)
	{
		final boolean open = open(key);
		final JPanel corner = Look.sides(Look.small(right, SOFT), new JLabel(open ? Look.UP : Look.DOWN));
		final JPanel fold = Look.sides(Look.small(name, Look.PLAIN), corner);
		fold.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ColorScheme.DARK_GRAY_COLOR), BorderFactory.createEmptyBorder(6, 7, 6, 7)));
		Look.click(fold, () ->
		{
			if (!folds.remove(key))
			{
				folds.add(key);
			}
			rebuild();
		});
		return fold;
	}

	private boolean open(String key)
	{
		return folds.contains(key);
	}

	/** Other weapons the player has for this style, to compare with the best one. */
	private void addNextBest(JPanel card, GearAdvisor gear, GearAdvisor.Setup best)
	{
		// The same weapon can be in the bank twice, for example charged and uncharged.
		final Set<String> names = new HashSet<>();
		names.add(best.worn[Equip.WEAPON].name);
		final List<GearAdvisor.Setup> others = gear.ranking().stream()
			.filter(setup -> names.add(setup.worn[Equip.WEAPON].name))
			.limit(3)
			.collect(Collectors.toList());
		if (others.isEmpty())
		{
			return;
		}
		card.add(fold("Next best weapons you have", "weapons", ""));
		if (!open("weapons"))
		{
			return;
		}
		final JPanel body = body();
		for (GearAdvisor.Setup setup : others)
		{
			final Equip weapon = setup.worn[Equip.WEAPON];
			body.add(Look.sides(text(weapon.name + (setup.style.melee() ? " (" + setup.style.toString().toLowerCase() + ")" : ""), Color.WHITE, BODY_TEXT - 28),
				Look.small(String.format(Locale.ENGLISH, "%.0f%%", (setup.dps / best.dps - 1) * 100), WARN)));
		}
		card.add(body);
	}

	/** Melee, ranged and magic side by side. A click shows the setup for that style. */
	private void addStyles(List<StyleAdvisor.Option> options, StyleAdvisor.Option shown)
	{
		content.add(Look.section("Which style?", "damage a second"));
		final JPanel tiles = new JPanel(new GridLayout(1, 0, 2, 0));
		tiles.setOpaque(false);
		final List<String> lines = new ArrayList<>();
		for (StyleAdvisor.Option option : options)
		{
			final boolean on = option == shown;
			final Color color = color(option.verdict);
			final JPanel tile = Look.card();
			tile.setLayout(new DynamicGridLayout(0, 1, 0, 3));
			tile.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 3, 0, on ? Look.ORANGE : ColorScheme.DARKER_GRAY_COLOR), BorderFactory.createEmptyBorder(5, 0, 5, 0)));
			final JLabel number = Look.label(option.setup == null ? "-" : String.format(Locale.ENGLISH, "%.1f", option.dps), FontManager.getRunescapeBoldFont(), color == SOFT ? Look.PLAIN : color);
			for (JLabel label : new JLabel[]{Look.small(option.choice.toString(), on ? Color.WHITE : SOFT), number, Look.small(option.verdict.brief, color)})
			{
				label.setHorizontalAlignment(SwingConstants.CENTER);
				tile.add(label);
			}
			final StringBuilder about = new StringBuilder(option.verdict.text);
			if (option.setup != null)
			{
				about.append(": ").append(option.setup.worn[Equip.WEAPON].name).append(option.setup.spell == null ? "" : ", " + option.setup.spell);
				Look.click(tile, () ->
				{
					chosen = option.choice;
					piece = 0;
					rebuild();
				});
			}
			else if (option.choice == GearAdvisor.Choice.BARRAGE)
			{
				lines.add("Barrage needs Desert Treasure I, 70 Magic and a staff for Ancient Magicks, such as the ancient staff.");
			}
			else if (option.verdict == StyleAdvisor.Verdict.NO_AMMO)
			{
				lines.add("Ranged needs at least " + Equip.HANDFUL + " arrows, bolts or javelins that your weapon can fire.");
			}
			if (option.text != null && !on)
			{
				about.append(".<br>").append(option.text);
			}
			if (option.choice == GearAdvisor.Choice.BARRAGE && option.setup != null)
			{
				about.append("<br>Damage per second on all targets together");
			}
			tile.setToolTipText("<html><body style='width:200px'>" + about + "</body></html>");
			tiles.add(tile);
		}
		content.add(tiles);
		if (shown != null && shown.text != null)
		{
			content.add(text(shown.text, Look.PLAIN, FULL_TEXT));
		}
		lines.forEach(line -> content.add(text(line, WARN, FULL_TEXT)));
		if (options.stream().filter(option -> option.setup != null).count() > 1)
		{
			content.add(text("Click on a style to see that gear.", SOFT, FULL_TEXT));
		}
	}

	private static Color color(StyleAdvisor.Verdict verdict)
	{
		switch (verdict)
		{
			case BEST:
			case GOOD:
			case GROUP:
				return GOOD;
			case SLOWER:
				return WARN;
			default:
				return SOFT;
		}
	}

	/** The strongest items that help here, and the ones that are quick to get. */
	private void addUpgrades(GearAdvisor gear, GearAdvisor.Setup setup, String place)
	{
		final Map<String, Equip> candidates = candidates();
		final List<Object> reasons = reasons(place, candidates.keySet());
		if (!reasons.equals(lastUpgradesFor))
		{
			lastUpgrades = gear.upgrades(state.gear, candidates, setup, effects);
			lastUpgradesFor = reasons;
		}
		showUpgrades(false);
	}

	/** Open goals and other items that can be of use. */
	private Map<String, Equip> candidates()
	{
		final Map<String, Equip> candidates = new HashMap<>(state.extraGear);
		candidates.values().removeIf(item -> state.goalGear.values().stream().anyMatch(goal -> goal.id == item.id));
		candidates.putAll(state.goalGear);
		// A prospector jacket or another skilling outfit is no armour to fight in.
		data.goals.stream().filter(goal -> goal.training != null && !COMBAT.contains(goal.training) && candidates.containsKey(goal.id) && candidates.get(goal.id).slot != Equip.WEAPON)
			.forEach(goal -> candidates.remove(goal.id));
		return candidates;
	}

	/** The goal behind every upgrade, by the name of the item: the closest one when there are more ways to get it. */
	private Map<String, CoachData.Goal> behindUpgrades(Map<String, Advisor.Reach> ways)
	{
		final Set<String> names = lastUpgrades.stream().map(upgrade -> upgrade.name).collect(Collectors.toSet());
		final Map<CoachData.Goal, String> all = new LinkedHashMap<>();
		data.goals.stream().filter(goal -> state.goalGear.containsKey(goal.id)).forEach(goal -> all.put(goal, state.goalGear.get(goal.id).name));
		data.extras.stream().filter(extra -> state.extraGear.containsKey(extra.id)).forEach(extra -> all.put(extra, state.extraGear.get(extra.id).name));
		all.values().retainAll(names);
		ways.putAll(advisor.reach(all.keySet(), state));
		final Map<String, CoachData.Goal> goals = new HashMap<>();
		all.forEach((goal, name) -> goals.merge(name, goal, (one, other) -> ways.get(other.id).away < ways.get(one.id).away ? other : one));
		return goals;
	}

	/** What the player can go and get right now comes first, and what still needs levels, quests or a stronger account after that. */
	private void showUpgrades(boolean run)
	{
		final Map<String, Advisor.Reach> ways = new HashMap<>();
		final Map<String, CoachData.Goal> goals = behindUpgrades(ways);
		final double least = lastUpgrades.stream().anyMatch(upgrade -> upgrade.percent >= (run ? SMALL_IN_A_RUN : SMALL)) ? run ? SMALL_IN_A_RUN : SMALL : 0.5;
		final List<GearAdvisor.Upgrade> damage = lastUpgrades.stream().filter(upgrade -> upgrade.percent >= least).collect(Collectors.toList());
		final List<GearAdvisor.Upgrade> armour = run ? Collections.emptyList()
			: lastUpgrades.stream().filter(upgrade -> upgrade.safer >= SMALL && upgrade.weaker <= upgrade.safer).collect(Collectors.toList());
		if (damage.isEmpty() && armour.isEmpty())
		{
			return;
		}
		content.add(Look.section("Upgrades", run ? "for the whole run" : "click for more"));
		final JPanel tabs = new JPanel(new GridLayout(1, 0, 0, 0));
		tabs.setOpaque(false);
		for (UpgradeTab tab : UpgradeTab.values())
		{
			if (tab != UpgradeTab.PROTECTION || !armour.isEmpty())
			{
				tabs.add(Look.tab(tab.text, FontManager.getRunescapeSmallFont(), tab == upgradeTab, 2, () ->
				{
					upgradeTab = tab;
					rebuild();
				}));
			}
		}
		content.add(tabs);
		final boolean safe = upgradeTab == UpgradeTab.PROTECTION && !armour.isEmpty();
		if (safe)
		{
			content.add(text("Less damage taken without a protection prayer.", SOFT, FULL_TEXT));
		}

		final ToDoubleFunction<GearAdvisor.Upgrade> gain = upgrade -> safe ? upgrade.safer : upgrade.percent;
		final ToDoubleFunction<GearAdvisor.Upgrade> hours = upgrade -> ways.get(goals.get(upgrade.name).id).card.hours;
		final List<GearAdvisor.Upgrade> now = new ArrayList<>();
		final List<GearAdvisor.Upgrade> later = new ArrayList<>();
		for (GearAdvisor.Upgrade upgrade : safe ? armour : damage)
		{
			final CoachData.Goal goal = goals.get(upgrade.name);
			(upgrade.needs.isEmpty() && !upgrade.owned && goal != null && ways.get(goal.id).missing.isEmpty() ? now : later).add(upgrade);
		}
		// Of two weapons only the better one counts, unless it takes longer.
		final List<GearAdvisor.Upgrade> best = now.stream().filter(upgrade -> now.stream().noneMatch(other -> other.slot == upgrade.slot && other != upgrade
			&& gain.applyAsDouble(other) >= gain.applyAsDouble(upgrade) && hours.applyAsDouble(other) <= hours.applyAsDouble(upgrade)
			&& (gain.applyAsDouble(other) > gain.applyAsDouble(upgrade) || hours.applyAsDouble(other) < hours.applyAsDouble(upgrade)))).collect(Collectors.toList());
		final Map<Integer, Integer> slots = new HashMap<>();
		// What takes very long for a small gain is for later, so that comes last.
		final Comparator<GearAdvisor.Upgrade> strongest = Comparator.comparing((GearAdvisor.Upgrade upgrade) -> hours.applyAsDouble(upgrade) >= LONG && hours.applyAsDouble(upgrade) > gain.applyAsDouble(upgrade) * HOURS_A_PERCENT)
			.thenComparing(Comparator.comparingDouble(gain).reversed());
		final List<GearAdvisor.Upgrade> first = best.stream().sorted(upgradeTab == UpgradeTab.QUICKEST ? Comparator.comparingDouble(hours).thenComparing(strongest) : strongest)
			.filter(upgrade -> slots.merge(upgrade.slot, 1, Integer::sum) <= MOST_IN_A_SLOT).limit(MOST_UPGRADES).collect(Collectors.toList());

		final ToIntFunction<GearAdvisor.Upgrade> away = upgrade -> upgrade.levels + (upgrade.owned || !goals.containsKey(upgrade.name) ? 0 : ways.get(goals.get(upgrade.name).id).away);
		final ToDoubleFunction<GearAdvisor.Upgrade> work = upgrade -> upgrade.owned || !goals.containsKey(upgrade.name) ? 0 : hours.applyAsDouble(upgrade);
		// A plateskirt of Saradomin is as good as rune platelegs: one of them is enough, and best the one that the player has.
		final List<GearAdvisor.Upgrade> useful = new ArrayList<>();
		final Map<GearAdvisor.Upgrade, String> asGood = new HashMap<>();
		later.sort(Comparator.comparingInt(away).thenComparingDouble(work).thenComparing(Comparator.comparingDouble(gain).reversed()));
		for (GearAdvisor.Upgrade upgrade : later)
		{
			final GearAdvisor.Upgrade other = useful.stream().filter(one -> one.slot == upgrade.slot && gain.applyAsDouble(one) > gain.applyAsDouble(upgrade) - AS_GOOD
				&& work.applyAsDouble(one) <= work.applyAsDouble(upgrade)).findFirst().orElse(null);
			if (other == null)
			{
				useful.add(upgrade);
			}
			else if (other.owned && !upgrade.owned && gain.applyAsDouble(other) < gain.applyAsDouble(upgrade) + AS_GOOD)
			{
				asGood.putIfAbsent(other, upgrade.name);
			}
		}
		final List<GearAdvisor.Upgrade> next = useful.stream().filter(upgrade -> away.applyAsInt(upgrade) <= TOO_FAR)
			.sorted(Comparator.comparingDouble((GearAdvisor.Upgrade upgrade) -> gain.applyAsDouble(upgrade) / (SOON + away.applyAsInt(upgrade))).reversed()).limit(MOST_LATER)
			.sorted(Comparator.comparingInt(away)).collect(Collectors.toList());
		final double most = Stream.concat(first.stream(), next.stream()).mapToDouble(gain).max().orElse(1);
		if (first.isEmpty())
		{
			content.add(text(next.isEmpty() ? "Nothing you can get now or soon makes much of a difference here." : "Nothing you can get right now makes much of a difference here.", Look.PLAIN, FULL_TEXT));
		}
		for (List<GearAdvisor.Upgrade> part : Arrays.asList(first, next))
		{
			if (part == next && !part.isEmpty())
			{
				content.add(Look.section("Later", "not possible yet"));
			}
			final JPanel list = Look.column(2);
			part.forEach(upgrade ->
			{
				final CoachData.Goal goal = goals.get(upgrade.name);
				list.add(upgradeRow(upgrade, goal, goal == null ? null : ways.get(goal.id), safe, most, asGood.get(upgrade)));
			});
			content.add(list);
		}
	}

	private JPanel upgradeRow(GearAdvisor.Upgrade upgrade, CoachData.Goal goal, Advisor.Reach way, boolean safe, double most, String asGood)
	{
		final boolean now = upgrade.needs.isEmpty() && !upgrade.owned && way != null && way.missing.isEmpty();
		final double gain = safe ? upgrade.safer : upgrade.percent;
		final JPanel names = Look.column(3);
		final JLabel title = text(upgrade.name, Color.WHITE, ITEM_TEXT - 36);
		title.setFont(FontManager.getRunescapeFont());
		names.add(Look.sides(title, Look.label(String.format(Locale.ENGLISH, safe ? "-%.0f%%" : "+%.0f%%", gain), FontManager.getRunescapeFont(), now ? GOOD : WARN)));
		final CoachData.Source source = goal == null || goal.source == null ? null : data.place(goal.source);
		final String from = source != null ? source.name : goal == null ? null : goal.where;
		if (from != null && !upgrade.owned)
		{
			final String coins = goal.coins == 0 || from.contains("coins") ? "" : ", for " + Advisor.number(goal.coins) + " coins";
			names.add(text(capital(from.endsWith(".") ? from.substring(0, from.length() - 1) : from) + coins + "." + (now ? " ~" + shortTime(way.card.hours) + "." : "")
				+ (upgrade.special && !safe ? " For its special attack." : ""), SOFT, ITEM_TEXT));
		}
		else if (upgrade.special && !safe)
		{
			names.add(text("For its special attack.", SOFT, ITEM_TEXT));
		}
		if (safe && upgrade.weaker >= 1)
		{
			names.add(text(String.format(Locale.ENGLISH, "Costs you %.0f%% of your damage.", upgrade.weaker), WARN, ITEM_TEXT));
		}
		if (!upgrade.needs.isEmpty())
		{
			names.add(text((upgrade.owned ? "You have it, but you" : "You") + " cannot use it yet: needs " + upgrade.needs + ".", BAD, ITEM_TEXT));
		}
		if (asGood != null)
		{
			names.add(text("Just as good as " + asGood + ".", SOFT, ITEM_TEXT));
		}
		if (way != null && !upgrade.owned)
		{
			inTheWay(way.missing).forEach(line -> names.add(text(line, WARN, ITEM_TEXT)));
		}
		names.add(Look.bar(gain / most, Look.GAIN, 2));
		final JPanel row = itemRow(upgrade.icon, names);
		final boolean path = goal != null && data.goals.contains(goal) && !advisor.isReached("goal:" + goal.id, state);
		row.setToolTipText(path ? "See the way there" : "Open on the OSRS Wiki");
		Look.click(row, () ->
		{
			if (path)
			{
				showPath("goal:" + goal.id);
			}
			else
			{
				openWiki(upgrade.name);
			}
		});
		return row;
	}

	/** What comes before an upgrade, in one or two short lines. */
	private static List<String> inTheWay(List<String> missing)
	{
		final String advice = "levels that make this doable: ";
		final List<String> lines = new ArrayList<>();
		missing.stream().filter(line -> line.startsWith(advice)).findFirst().ifPresent(line -> lines.add("Too hard now. Advised: " + line.substring(advice.length()) + "."));
		// The levels to use it are in the line above.
		final List<String> others = missing.stream().filter(line -> !line.startsWith(advice) && !line.contains(" to use it")).collect(Collectors.toList());
		if (!others.isEmpty())
		{
			lines.add("First: " + others.stream().limit(MOST_IN_THE_WAY).collect(Collectors.joining(", ")) + (others.size() > MOST_IN_THE_WAY ? " and " + (others.size() - MOST_IN_THE_WAY) + " more" : "") + ".");
		}
		return lines;
	}

	/** The Combat Achievements that are still open here, the easiest first. */
	private void addAchievements(CoachData.Source source)
	{
		if (source.achievements == null)
		{
			return;
		}
		final List<Achievement> all = state.achievements.stream().filter(task -> task.isFor(source.achievements)).collect(Collectors.toList());
		if (all.isEmpty())
		{
			return;
		}
		final List<Achievement> open = all.stream().filter(task -> !state.achieved.contains(task.id))
			.sorted(Comparator.comparingInt(task -> task.tier)).collect(Collectors.toList());
		content.add(Look.section("Combat Achievements", (all.size() - open.size()) + " of " + all.size()));
		if (open.isEmpty())
		{
			content.add(signed(Look.CHECK, "All done here!", GOOD, FULL_TEXT));
			return;
		}
		final int most = open("achievements") ? open.size() : Math.min(OPEN_ACHIEVEMENTS, open.size());
		final JPanel card = Look.card();
		final JPanel body = body();
		for (Achievement task : open.subList(0, most))
		{
			body.add(Look.sides(text(task.name, Color.WHITE, BODY_TEXT - 34), Look.small(Achievement.TIERS[task.tier], Look.PLAIN)));
			body.add(text(task.description, SOFT, BODY_TEXT));
		}
		card.add(body);
		if (open.size() > OPEN_ACHIEVEMENTS)
		{
			card.add(fold(open("achievements") ? "Fewer" : (open.size() - most) + " more", "achievements", ""));
		}
		content.add(card);
	}

	/** How long the supplies last, and what to make first. */
	private void addTrips(JPanel lines, InventoryAdvisor.Plan plan, int width)
	{
		if (plan.trips < 0 || plan.nothingFound || state.account == Account.ULTIMATE)
		{
			// Without a bank there is only what the player has with him.
			return;
		}
		lines.add(text(plan.trips == 0 ? "Not enough " + plan.first + " for a full trip." : plan.trips > 99 ? "You have plenty of supplies for this." : "Supplies for about " + plan.trips
			+ (plan.trips == 1 ? " trip" : " trips") + ". First to run out: " + plan.first + ".", plan.trips < FEW_TRIPS ? WARN : GOOD, width));
		if (plan.trips < FEW_TRIPS && plan.make != null)
		{
			lines.add(text(plan.make, SOFT, width));
		}
	}

	private SpecialAdvisor.Plan specials(GearAdvisor gear, CoachData.Source source, GearAdvisor.Choice choice, GearAdvisor.Setup setup)
	{
		return new SpecialAdvisor(gear, effects, source.target, setup).plan(gear.wearable(state.gear), state.pins.specials(source.id, choice.name()));
	}

	private InventoryAdvisor.Plan inventory(GearAdvisor gear, CoachData.Source source, GearAdvisor.Choice choice, GearAdvisor.Setup setup)
	{
		final SpecialAdvisor.Plan specials = specials(gear, source, choice, setup);
		return new InventoryAdvisor(data, state, source, choice, setup).plan(specials == null ? Collections.emptyList() : specials.weapons);
	}

	/** Warns under the main advice when the supplies for it are nearly gone. */
	private void addSupplies(Suggestion main)
	{
		final CoachData.Source source = main.source == null ? null : data.place(main.source);
		if (source == null || source.target == null || source.kit == null || !hasGear(source.id))
		{
			return;
		}
		if (source.run != null)
		{
			final RunResult result = run(source);
			if (result != null && result.run.start != null)
			{
				final RunAdvisor run = result.run;
				addTrips(content, new InventoryAdvisor(data, state, source, run.parts.get(0).choice, run.start).plan(run), FULL_TEXT);
			}
			return;
		}
		final StyleAdvisor.Option best = StyleAdvisor.first(StyleAdvisor.compare(state, source));
		if (best != null)
		{
			addTrips(content, inventory(new GearAdvisor(state, source, best.choice), source, best.choice, best.setup), FULL_TEXT);
		}
	}

	private void fillSlayer()
	{
		final SlayerAdvisor slayer = new SlayerAdvisor(data, state);
		content.add(Look.section("Your task", ""));
		final JPanel card = Look.card();
		if (state.slayerTask == null)
		{
			final JPanel body = body();
			body.add(text("You have no task right now.", Color.WHITE, BODY_TEXT));
			card.add(body);
		}
		else
		{
			final SlayerAdvisor.Advice now = slayer.advise(state.slayerTask);
			final JLabel verdict = Look.label(TaskKind.of(now.verdict).advice, FontManager.getRunescapeFont(), color(now.verdict));
			verdict.setIcon(now.verdict == SlayerAdvisor.Verdict.DO ? Look.CHECK : now.verdict == SlayerAdvisor.Verdict.BLOCK ? Look.CROSS : null);
			card.add(head(icon(0, "SLAYER"), capital(state.slayerTask), state.slayerLeft + " left", verdict));
			final JPanel body = body();
			body.add(text(now.why, Color.WHITE, BODY_TEXT));
			if (!now.cost.isEmpty())
			{
				body.add(text(now.cost, SOFT, BODY_TEXT));
			}
			final List<Place> all = placesFor(state.slayerTask);
			final JPanel row = new JPanel(new GridLayout(1, 0, 4, 0));
			row.setOpaque(false);
			all.forEach(place -> (all.size() == 1 ? row : body).add(Look.button(all.size() == 1 ? "Best gear" : "Gear: " + place, "Your best setup for this", () -> showGear(place.source.id))));
			all.stream().filter(place -> place.source.map != null).findFirst().ifPresent(place -> row.add(routeButton("Map", place.source.name, place.source.map)));
			row.add(Look.button("Wiki", "Open on the OSRS Wiki", () -> openWiki(state.slayerTask)));
			body.add(row);
			all.stream().filter(place -> place.source.map != null).findFirst().ifPresent(place -> addMarked(body, place.source.map, BODY_TEXT));
			card.add(body);
		}
		content.add(card);
		addMasters();
		addTasks(slayer);
	}

	private void addMasters()
	{
		final SlayerPoints points = new SlayerPoints(data, state);
		final CoachData.Master next = points.nextMaster();
		content.add(Look.section("Next task", ""));
		final JPanel card = Look.card();
		final JPanel names = Look.column(3);
		names.add(Look.label(points.name(next), FontManager.getRunescapeFont(), Color.WHITE));
		names.add(text(next.where, SOFT, BODY_TEXT - 48));
		final JPanel right = new JPanel(new GridBagLayout());
		right.setOpaque(false);
		final JButton route = routeButton("Route", points.name(next), next.map);
		route.setPreferredSize(new Dimension(54, route.getPreferredSize().height));
		right.add(route);
		final JPanel top = Look.sides(names, right);
		top.setBorder(BorderFactory.createEmptyBorder(6, 7, 6, 7));
		card.add(top);
		if (next.map.equals(marked))
		{
			final JPanel line = Look.column(0);
			line.setBorder(BorderFactory.createEmptyBorder(0, 7, 7, 7));
			addMarked(line, next.map, BODY_TEXT);
			card.add(line);
		}
		card.add(fold("All masters and their points", "masters", ""));
		if (open("masters"))
		{
			final JPanel body = body();
			for (CoachData.Master master : data.masters)
			{
				final String missing = points.missing(master);
				if (!missing.isEmpty())
				{
					// What he is like only matters once you can go there.
					final JLabel later = text(points.name(master) + ": needs " + missing + ".", SOFT, BODY_TEXT);
					later.setToolTipText("<html><body style='width:200px'>" + points.describe(master) + "</body></html>");
					body.add(later);
					continue;
				}
				body.add(text(points.name(master) + (master == points.master() ? " (best for you now)" : ""), Color.WHITE, BODY_TEXT));
				body.add(text(points.describe(master), SOFT, BODY_TEXT));
			}
			card.add(body);
		}
		content.add(card);

		content.add(Look.section("Points", ""));
		content.add(numbers(Advisor.number(state.slayerPoints), "points", Advisor.number(state.slayerStreak), "tasks in a row"));
		final JPanel body = body();
		if (points.points(points.master()) > 0)
		{
			body.add(Look.row(state.slayerStreak % 10, Integer.toString(points.tenth())));
		}
		body.add(text(points.next(), Look.PLAIN, BODY_TEXT));
		final JPanel row = Look.card();
		row.add(body);
		content.add(row);
	}

	/** Two large numbers next to each other. */
	private static JPanel numbers(String first, String of, String second, String ofSecond)
	{
		final JPanel both = new JPanel(new GridLayout(1, 0, 2, 0));
		both.setOpaque(false);
		for (String[] pair : new String[][]{{first, of}, {second, ofSecond}})
		{
			final JPanel body = Look.column(0);
			body.setBorder(BorderFactory.createEmptyBorder(4, 7, 6, 4));
			body.add(Look.label(pair[0], pair[0].length() > LARGE_LETTERS ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeFont().deriveFont(32f), Color.WHITE));
			body.add(Look.small(pair[1], SOFT));
			final JPanel card = Look.card();
			card.add(body);
			both.add(card);
		}
		return both;
	}

	/** Every task this account can get, by what to do with it. */
	private void addTasks(SlayerAdvisor slayer)
	{
		content.add(Look.section("Which tasks?", ""));
		final Map<TaskKind, List<SlayerAdvisor.Advice>> all = new EnumMap<>(TaskKind.class);
		final JPanel tabs = new JPanel(new GridLayout(1, 0, 0, 0));
		tabs.setOpaque(false);
		for (TaskKind other : TaskKind.values())
		{
			// What brings a goal closer comes first.
			all.put(other, slayer.with(other.verdict).stream().sorted(Comparator.comparing((SlayerAdvisor.Advice advice) -> !advice.goal)).collect(Collectors.toList()));
			tabs.add(Look.tab(other.label + " " + all.get(other).size(), FontManager.getRunescapeSmallFont(), other == tasks, 2, () ->
			{
				tasks = other;
				folds.remove("tasks");
				rebuild();
			}));
		}
		content.add(tabs);
		final List<SlayerAdvisor.Advice> picked = all.get(tasks);
		if (picked.isEmpty())
		{
			content.add(text("None of the tasks you can get now.", SOFT, FULL_TEXT));
		}
		else if (!picked.get(0).cost.isEmpty())
		{
			content.add(text(picked.get(0).cost, SOFT, FULL_TEXT));
		}
		final int most = open("tasks") ? picked.size() : Math.min(PER_KIND, picked.size());
		final JPanel list = Look.column(2);
		for (SlayerAdvisor.Advice advice : picked.subList(0, most))
		{
			final JPanel names = Look.column(3);
			names.setOpaque(true);
			names.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			names.setBorder(BorderFactory.createEmptyBorder(5, 7, 6, 7));
			names.add(Look.sides(Look.label(advice.task, FontManager.getRunescapeFont(), Color.WHITE), advice.goal ? new JLabel(Look.FLAG) : null));
			names.add(text(advice.why, SOFT, BODY_TEXT));
			list.add(names);
		}
		content.add(list);
		if (picked.size() > PER_KIND)
		{
			content.add(Look.link(open("tasks") ? "Fewer" : (picked.size() - most) + " more", null, () ->
			{
				if (!folds.remove("tasks"))
				{
					folds.add("tasks");
				}
				rebuild();
			}));
		}
		content.add(text(state.combatLevel() < MANY_TASKS ? "Do every task you get for now. More tasks to look for or to skip show up here from about combat level " + MANY_TASKS + "."
			: "The list changes with your open goals.", SOFT, FULL_TEXT));
	}

	private static Color color(SlayerAdvisor.Verdict verdict)
	{
		switch (verdict)
		{
			case DO:
				return GOOD;
			case FINE:
				return SOFT;
			case SKIP:
				return WARN;
			default:
				return BAD;
		}
	}

	private void fillWeek()
	{
		final Week week = state.week;
		if (week == null)
		{
			content.add(text("Your week starts once you are logged in.", SOFT, FULL_TEXT));
			return;
		}

		content.add(Look.section("This week", "since " + week.monday.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))));
		final Map<String, Integer> gained = new HashMap<>();
		week.xp.forEach((skill, xp) -> gained.put(skill, state.xp.getOrDefault(skill, xp) - xp));
		final long total = gained.values().stream().mapToLong(Integer::longValue).sum();
		final int levels = week.xp.entrySet().stream()
			.mapToInt(e -> state.level(e.getKey()) - Advisor.levelFor(e.getValue())).sum();
		content.add(numbers(Advisor.number(total), "XP", Advisor.number(levels), levels == 1 ? "level" : "levels"));

		final List<Map.Entry<String, Integer>> skills = gained.entrySet().stream()
			.filter(e -> e.getValue() > 0)
			.sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
			.limit(6)
			.collect(Collectors.toList());
		if (!skills.isEmpty())
		{
			content.add(Look.section("Most trained", "XP"));
			final JPanel body = body();
			for (Map.Entry<String, Integer> skill : skills)
			{
				final JPanel names = Look.column(4);
				names.setBorder(BorderFactory.createEmptyBorder(5, 0, 0, 0));
				names.add(Look.sides(Look.small(Advisor.skillName(skill.getKey()), Color.WHITE), Look.small(Advisor.number(skill.getValue()), Color.WHITE)));
				names.add(Look.bar((double) skill.getValue() / skills.get(0).getValue(), Look.PLAIN, 3));
				final JPanel line = Look.sides(names, null);
				final JLabel icon = icon(0, skill.getKey());
				icon.setPreferredSize(new Dimension(28, 28));
				line.add(icon, BorderLayout.WEST);
				body.add(line);
			}
			final JPanel card = Look.card();
			card.add(body);
			content.add(card);
		}
		addGoalProgress(week);
		final List<CoachData.Goal> reached = week.reached(state, data.goals);
		if (!reached.isEmpty())
		{
			content.add(Look.section("Goals reached", Integer.toString(reached.size())));
			final JPanel body = body();
			reached.forEach(goal -> body.add(signed(Look.CHECK, goal.name, Color.WHITE, BODY_TEXT)));
			final JPanel card = Look.card();
			card.add(body);
			content.add(card);
		}
		if (week.needsBank(data.goals))
		{
			content.add(text("Open your bank to keep track of the goals you reach this week.", SOFT, FULL_TEXT));
		}
		final JPanel kills = body();
		data.sources.stream().filter(source -> week.kills.containsKey(source.id) && state.killCounts.getOrDefault(source.id, 0) > week.kills.get(source.id))
			.forEach(source -> kills.add(Look.sides(text(source.name, Color.WHITE, BODY_TEXT - 30),
				Look.small(Advisor.number(state.killCounts.get(source.id) - week.kills.get(source.id)), Color.WHITE))));
		if (kills.getComponentCount() > 0)
		{
			content.add(Look.section("Kills", ""));
			final JPanel card = Look.card();
			card.add(kills);
			content.add(card);
		}
	}

	/** Shows how much closer the goals of the player are than on Monday. */
	private void addGoalProgress(Week week)
	{
		final List<String> goals = state.goals().stream().filter(key -> advisor.name(key) != null).collect(Collectors.toList());
		content.add(Look.section("Closer to your goals", ""));
		if (!goals.isEmpty())
		{
			content.add(text("Click on a goal to see the way there.", SOFT, FULL_TEXT));
		}
		if (goals.isEmpty())
		{
			content.add(text("Set a goal to see how much closer you get each week.", SOFT, FULL_TEXT));
			return;
		}
		final List<Suggestion> all = advisor.advise(state, Mode.ALL);
		final JPanel list = Look.column(2);
		for (String key : goals)
		{
			final Advisor.Need now = advisor.need(key, state, state.xp);
			final int less = advisor.need(key, state, week.xp).xp - now.xp;
			final GoalPath way = new GoalPath(data, advisor, state, key, cardOf(key, all), false);
			final JPanel names = Look.column(3);
			final JLabel title = text(way.name, Color.WHITE, ITEM_TEXT);
			title.setFont(FontManager.getRunescapeFont());
			names.add(title);
			names.add(Look.small(way.text, way.waiting != null ? WARN : way.part >= 1 ? GOOD : SOFT));
			if (!way.done && (less > 0 || now.xp > 0))
			{
				names.add(Look.sides(Look.small("+" + Advisor.number(Math.max(0, less)) + " XP", less > 0 ? GOOD : SOFT), Look.small(Advisor.number(now.xp) + " to go", SOFT)));
			}
			names.add(Look.bar(way.part, way.part >= 1 && way.waiting == null ? GOOD : Look.ORANGE, 3));
			final JPanel row = itemRow(way.icon, names);
			if (way.icon == 0)
			{
				row.remove(((BorderLayout) row.getLayout()).getLayoutComponent(BorderLayout.WEST));
				row.add(icon(0, way.skill), BorderLayout.WEST);
			}
			row.setToolTipText("See the way there");
			Look.click(row, () -> showPath(key));
			list.add(row);
		}
		content.add(list);
	}

	private static JPanel box()
	{
		final JPanel box = new JPanel(new DynamicGridLayout(0, 1, 0, 3));
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		box.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
		return box;
	}

	/** The icon of an item, of a skill, or of a quest when it is neither. */
	private JLabel icon(int item, String skill)
	{
		final JLabel label = new JLabel();
		label.setPreferredSize(new Dimension(36, 32));
		label.setVerticalAlignment(SwingConstants.TOP);
		label.setHorizontalAlignment(SwingConstants.CENTER);
		if (item > 0)
		{
			itemManager.getImage(item).addTo(label);
		}
		else if (skill != null)
		{
			label.setIcon(new ImageIcon(skillIconManager.getSkillImage(Skill.valueOf(skill))));
			label.setVerticalAlignment(SwingConstants.CENTER);
		}
		else
		{
			label.setText("Q");
			label.setFont(FontManager.getRunescapeBoldFont().deriveFont(32f));
			label.setForeground(new Color(0, 180, 216));
			label.setVerticalAlignment(SwingConstants.CENTER);
		}
		return label;
	}

	private static void openWiki(String page)
	{
		final String query = URLEncoder.encode(page, StandardCharsets.UTF_8);
		LinkBrowser.browse("https://oldschool.runescape.wiki/w/Special:Search?search=" + query);
	}

	/** Opens a form on GitHub that is filled in for a part, with nothing about the player in it. He sees it all, and decides whether to send it. */
	private static void report(String about, String shown)
	{
		final String text = (shown == null ? "" : "**The plugin says**\n" + shown + "\n\n") + "**What is wrong**\n\n\n**What it should be, with a link to the wiki if you have one**\n\n\n"
			+ "_Everyone can read this, so leave out your login name and e-mail address._";
		LinkBrowser.browse(ISSUES + "?title=" + URLEncoder.encode("Wrong info: " + about, StandardCharsets.UTF_8) + "&body=" + URLEncoder.encode(text, StandardCharsets.UTF_8));
	}

	/** What is on the page now, for a report. */
	private String page()
	{
		return path != null ? "the way to " + advisor.name(path) : view == View.GEAR ? "gear for " + place.source.label()
			: view.label + " page" + (view == View.SLAYER && state.slayerTask != null ? ", task " + state.slayerTask : "");
	}

	/** Rounded to what an estimate is worth: minutes for something short, whole hours for something long. */
	static String time(double hours)
	{
		final double exact = hours * 60;
		final long step = exact < 10 ? 1 : exact < 57.5 ? 5 : 10;
		final long minutes = Math.max(1, Math.round(exact / step) * step);
		if (minutes < 60)
		{
			return "about " + minutes + (minutes == 1 ? " minute" : " minutes");
		}
		if (minutes < 180)
		{
			return "about " + minutes / 60 + (minutes / 60 == 1 ? " hour" : " hours") + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " min");
		}
		return "about " + Math.round(hours) + " hours";
	}

	private static JLabel text(String text, Color color, int width)
	{
		final JLabel label = new JLabel("<html><body style='width:" + width + "px'>" + text + "</body></html>");
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		return label;
	}
}
