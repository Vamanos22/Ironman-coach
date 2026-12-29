package com.ironmancoach;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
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
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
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
	/** Letters of a text in a row, which is two or three lines. */
	private static final int LONGEST_LINE = 62;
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
	private final JComboBox<Place> placeBox = new JComboBox<>();
	private final JComboBox<String> groupBox = new JComboBox<>(new String[]{"Bosses", "Raids", "Waves", "Slayer", "Minigames"});
	private final List<Place> places = new ArrayList<>();
	private View view = View.NOW;
	/** The goal whose page is open, or null. */
	private String path;
	/** What is open in the list with other things to do, or null. */
	private String opened;
	private Kind kind = Kind.ALL;
	private boolean otherWays;
	/** True while the player looks for a goal to add. */
	private boolean adding;
	private final JTextField search = new JTextField();
	private final JPanel found = Look.column(0);
	/** The place the player is going to, or null. */
	private String going;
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
		places.removeIf(place -> "Raids|Waves".contains(place.source.group) && place.source.run == null);
		places.sort(Comparator.comparing(Place::toString));
		fillPlaces("Bosses");
		groupBox.setFocusable(false);
		groupBox.addActionListener(e ->
		{
			fillPlaces((String) groupBox.getSelectedItem());
			chosen = null;
			rebuild();
		});
		placeBox.setFocusable(false);
		placeBox.addActionListener(e ->
		{
			chosen = null;
			rebuild();
		});

		search.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		search.setForeground(Color.WHITE);
		search.setCaretColor(Color.WHITE);
		search.setFont(FontManager.getRunescapeSmallFont());
		search.setBorder(BorderFactory.createEmptyBorder(6, 7, 6, 7));
		search.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				find();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				find();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				find();
			}
		});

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
		if (active && !(state != null && adding && search.isFocusOwner()))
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
		chosen = null;
		places.stream().filter(place -> place.source.id.equals(source)).findFirst().ifPresent(place ->
		{
			groupBox.setSelectedItem(place.source.group);
			placeBox.setSelectedItem(place);
		});
		show(View.GEAR);
	}

	private void fillPlaces(String group)
	{
		final DefaultComboBoxModel<Place> model = new DefaultComboBoxModel<>();
		places.stream().filter(place -> group.equals(place.source.group)).forEach(model::addElement);
		placeBox.setModel(model);
	}

	/** Places that count for a Slayer task, the task monster itself first. */
	private List<Place> placesFor(String task)
	{
		final String name = task.toLowerCase();
		return places.stream()
			.filter(place -> place.source.tasks != null && place.source.tasks.stream().anyMatch(name::contains))
			.sorted(Comparator.comparing((Place place) -> !"Slayer".equals(place.source.group)))
			.collect(Collectors.toList());
	}

	private void rebuild()
	{
		if (state == null || view != View.NOW || path != null && advisor.name(path) == null)
		{
			path = null;
		}
		viewButtons.forEach((v, button) -> Look.mark(button, v == view, 3));
		controls.removeAll();
		if (view == View.NOW && path == null)
		{
			controls.add(choices);
		}
		else if (view == View.GEAR)
		{
			controls.add(groupBox);
			controls.add(placeBox);
		}
		controls.revalidate();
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
			tiles.add(tile(new GoalPath(data, advisor, state, key, cardOf(key, all)), key, tiles.getComponentCount() + 1));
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
		else if (goals.isEmpty())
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
		final boolean ready = way.part >= 1;
		final JLabel label = Look.small(way.label, ready ? GOOD : Look.PLAIN);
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
		final GoalPath way = new GoalPath(data, advisor, state, key, cardOf(key, all));
		final JButton back = Look.link("All goals", "Back to the page with all your goals", () ->
		{
			path = null;
			rebuild();
		});
		back.setIcon(Look.BACK);
		content.add(back);

		final JPanel card = Look.card();
		card.add(head(icon(way.icon, way.skill), way.name, way.text, way.hours > 0 && !way.done ? "~" + shortTime(way.hours) : ""));
		card.add(Look.bar(way.part, way.part >= 1 ? GOOD : Look.ORANGE, 4));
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
		if (now && (step.map != null || step.wiki != null))
		{
			final JPanel buttons = new JPanel(new GridLayout(1, 0, 4, 0));
			buttons.setOpaque(false);
			if (step.map != null)
			{
				final Suggestion place = new Suggestion();
				place.title = step.name;
				place.map = step.map;
				buttons.add(Look.button("Map", "Show or hide it on the world map", () -> actions.showOnMap(place)));
			}
			if (step.wiki != null)
			{
				buttons.add(Look.button("Wiki", "Open on the OSRS Wiki", () -> openWiki(step.wiki)));
			}
			lines.add(buttons);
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
			content.add(text("Nothing of this kind for now.", SOFT, FULL_TEXT));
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
		lines.add(text(brief(start(line)), SOFT, ROW_TEXT));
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

	/** The start of a text, as much as fits in two or three short lines. */
	private static String start(String text)
	{
		if (text.length() <= LONGEST_LINE)
		{
			return text;
		}
		final String start = text.substring(0, LONGEST_LINE);
		return start.substring(0, Math.max(start.lastIndexOf(' '), LONGEST_LINE / 2)).replaceFirst("[ ,.:;(]+$", "") + "…";
	}

	/** What is nearly possible, with the first thing that is missing. A click shows the whole way there. */
	private void addAlmost(List<Suggestion> all)
	{
		final List<Suggestion> picked = all.stream().filter(s -> s.type == Suggestion.Type.LOCKED && !state.isGoal(s.key)).limit(PER_LIST).collect(Collectors.toList());
		if (picked.isEmpty())
		{
			return;
		}
		content.add(Look.section("Almost ready", ""));
		final JPanel list = Look.column(2);
		for (Suggestion s : picked)
		{
			final JPanel names = Look.column(3);
			final JLabel title = text(s.title, Color.WHITE, ROW_TEXT - 6);
			title.setFont(FontManager.getRunescapeFont());
			names.add(title);
			final int more = s.missing.size() - 1;
			names.add(text(capital(brief(start(s.missing.get(0).replace("levels that make this doable: ", "advised: ")))) + (more > 0 ? " and " + more + " more" : ""), BAD, ROW_TEXT - 6));
			names.add(Look.bar(new GoalPath(data, advisor, state, s.key, s).part, Look.PLAIN, 2));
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
	private static JPanel head(JLabel icon, String name, String left, String time)
	{
		final JPanel names = Look.column(3);
		JLabel title = Look.label(name, FontManager.getRunescapeBoldFont(), Look.ORANGE);
		if (title.getPreferredSize().width > HEAD_WIDTH)
		{
			title = text(name, Look.ORANGE, HEAD_TEXT);
			title.setFont(FontManager.getRunescapeBoldFont());
		}
		names.add(title);
		names.add(Look.sides(Look.small(left, Look.PLAIN), Look.label(time, FontManager.getRunescapeFont(), Color.WHITE)));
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
		card.add(head(icon(s.icon, s.skill), s.title, s.type == Suggestion.Type.QUEST ? "Quest" : s.left != null ? s.left : "Item", clock(s)));
		card.add(Look.bar(s.part, Look.ORANGE, 4));
		final JPanel body = body();
		addDetails(body, s, true);
		body.add(buttons(s));
		card.add(body);
		if (s.type == Suggestion.Type.SKILL && !s.also.isEmpty())
		{
			final JPanel fold = Look.sides(Look.small(s.also.size() + (s.also.size() == 1 ? " other way" : " other ways"), Look.PLAIN), new JLabel(otherWays ? Look.UP : Look.DOWN));
			fold.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ColorScheme.DARK_GRAY_COLOR), BorderFactory.createEmptyBorder(6, 7, 6, 7)));
			Look.click(fold, () ->
			{
				otherWays = !otherWays;
				rebuild();
			});
			card.add(fold);
			if (otherWays)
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
		if (s.gearPace && !clock(s).isEmpty())
		{
			lines.add(text("The time is with the gear you have now.", SOFT, BODY_TEXT));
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
			row.add(Look.button("Map", "Show or hide it on the world map", () -> actions.showOnMap(s)));
		}
		row.add(Look.button("Wiki", "Open on the OSRS Wiki", () -> openWiki(s.wiki)));
		row.add(goalButton(s.key, "Goal"));
		row.add(Look.button("Hide", hideTip(s), () -> actions.hide(s)));
		all.add(row);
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
			addItem(menu, "Show on world map", () -> actions.showOnMap(s));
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
		final List<Equip> worn = GearAdvisor.worn(outfit.setup);
		if (!worn.isEmpty())
		{
			content.add(header("WHAT TO WEAR"));
			final JPanel list = box();
			worn.forEach(item -> list.add(itemLine(item.id, item.name, null, GOOD)));
			content.add(list);
		}
		if (!outfit.missing.isEmpty())
		{
			content.add(text("Would also help: " + String.join(", ", outfit.missing) + ".", SOFT, FULL_TEXT));
		}
		addRisk(source);
		addInventory(source, outfit.setup, new InventoryAdvisor(data, state, source, null, outfit.setup).minigame());
		addAchievements(source);
	}

	private void fillGear()
	{
		final CoachData.Source source = ((Place) placeBox.getSelectedItem()).source;
		if (source.map != null)
		{
			final Suggestion place = new Suggestion();
			place.title = source.name;
			place.map = source.map;
			content.add(button("Show route on the map", "Show or hide it on the world map, with a route when you have the Shortest Path plugin", () -> actions.showOnMap(place)));
		}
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
		final StyleAdvisor.Option shown = options.stream()
			.filter(option -> option.choice == chosen && option.setup != null).findFirst().orElse(StyleAdvisor.first(options));
		if (source.unit == null)
		{
			content.add(text(weakness(source.target), Color.WHITE, FULL_TEXT));
		}
		addStyles(options, shown);
		if (shown == null)
		{
			content.add(text("You have no suitable weapon for this boss yet.", WARN, FULL_TEXT));
			return;
		}
		final GearAdvisor gear = new GearAdvisor(state, source, shown.choice);
		final GearAdvisor.Setup setup = gear.best(state.gear);

		content.add(header("YOUR " + shown.choice.name() + " SETUP" + (shown.choice == GearAdvisor.Choice.MELEE ? ": " + setup.style.toString().toUpperCase() : "")));
		final JPanel list = box();
		for (Equip item : GearAdvisor.worn(setup))
		{
			list.add(itemLine(item.id, item.name, null, GOOD));
			addPlace(list, item.id);
			final String passive = effects.passive(item, setup);
			if (passive != null)
			{
				list.add(text(passive, SOFT, FULL_TEXT - 10));
			}
			final String here = GearAdvisor.noteFor(source.target, item);
			if (here != null)
			{
				list.add(text(here, GOOD, FULL_TEXT - 10));
			}
		}
		// An item that does a little less damage, but has another reason to bring it here.
		final Set<String> shownNotes = GearAdvisor.worn(setup).stream().map(item -> GearAdvisor.noteFor(source.target, item)).collect(Collectors.toSet());
		for (Equip item : gear.wearable(state.gear))
		{
			final String here = GearAdvisor.noteFor(source.target, item);
			final Equip weapon = setup.worn[Equip.WEAPON];
			if (here != null && !(item.slot == Equip.SHIELD && weapon.twoHanded) && setup.style.melee() && shownNotes.add(here))
			{
				list.add(itemLine(item.id, "Option: " + item.name, null, WARN));
				list.add(text(here, SOFT, FULL_TEXT - 10));
			}
		}
		content.add(list);
		if (setup.spell != null)
		{
			content.add(text("Cast " + setup.spell + ". Check that you have the runes."
				+ (shown.choice == GearAdvisor.Choice.BARRAGE ? " Counted for " + gear.barrageTargets() + " targets at once." : ""), WARN, FULL_TEXT));
		}
		content.add(text(String.format(Locale.ENGLISH, "About %.1f damage per second.", shown.dps), GOOD, FULL_TEXT));
		addNextBest(gear, setup);
		if (source.target.note != null)
		{
			content.add(text(source.target.note, WARN, FULL_TEXT));
		}
		addRisk(source);

		if (source.kit != null)
		{
			addInventory(source, setup, inventory(gear, source, shown.choice, setup));
		}
		addSpecials(gear, source, setup);
		addCombos(setup, gear.wearable(state.gear));

		addUpgrades(gear, setup, source.id + shown.choice);
		addAchievements(source);
		content.add(text("Counts your levels, your best prayer, a potion, set effects and special attacks. Percentages are faster kills on average.",
			ColorScheme.MEDIUM_GRAY_COLOR, FULL_TEXT));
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
			new HashSet<>(candidates), new HashSet<>(state.finishedQuests), new HashSet<>(state.varbits), String.valueOf(state.slayerTask));
	}

	/** What dying costs a hardcore in this place. */
	private void addRisk(CoachData.Source source)
	{
		final String risk = Advisor.risk(source.death, state);
		if (risk != null)
		{
			content.add(text(risk, state.account.risks(source.death == CoachData.Death.SAFE) ? BAD : GOOD, FULL_TEXT));
		}
	}

	/** One set of gear and switches for a whole raid or all waves. */
	private void fillRun(CoachData.Source source)
	{
		final RunResult result = run(source);
		if (result == null)
		{
			content.add(text("Working out the best setup for the whole run...", SOFT, FULL_TEXT));
			return;
		}
		final RunAdvisor run = result.run;
		if (run.start == null)
		{
			content.add(text("You have no suitable weapons for this yet.", WARN, FULL_TEXT));
			return;
		}
		content.add(text("One setup for the whole run: this is what you wear at the start, and what you switch to.", SOFT, FULL_TEXT));
		content.add(header("WEAR AT THE START"));
		final JPanel worn = box();
		for (Equip item : GearAdvisor.worn(run.start))
		{
			worn.add(itemLine(item.id, item.name, null, GOOD));
			addPlace(worn, item.id);
		}
		content.add(worn);

		if (!run.switches.isEmpty())
		{
			content.add(header("SWITCHES (" + run.switches.size() + ")"));
			final JPanel list = box();
			for (Equip item : run.switches)
			{
				list.add(itemLine(item.id, item.name, null, GOOD));
				addPlace(list, item.id);
				list.add(text("For " + run.uses(item) + ".", SOFT, FULL_TEXT - 10));
			}
			content.add(list);
		}
		if (!run.specials.isEmpty())
		{
			content.add(header("SPECIAL ATTACKS"));
			final JPanel list = box();
			run.specials.forEach((item, where) ->
			{
				list.add(itemLine(item.id, item.name, null, GOOD));
				addPlace(list, item.id);
				list.add(text("At " + where + ".", SOFT, FULL_TEXT - 10));
			});
			content.add(list);
		}
		if (!run.without.isEmpty())
		{
			content.add(text("You have no good weapon yet for: " + String.join(", ", run.without) + ".", WARN, FULL_TEXT));
		}
		content.add(text(String.format(Locale.ENGLISH, "With these switches you do %.0f%% of the damage you could do with unlimited space.", run.quality() * 100), GOOD, FULL_TEXT));

		addInventory(source, run.start, new InventoryAdvisor(data, state, source, run.parts.get(0).choice, run.start).plan(run));
		addFights(source, run);
		if (source.target.note != null)
		{
			content.add(text(source.target.note, WARN, FULL_TEXT));
		}
		addRisk(source);
		// Upgrades for the longest fights, counted for the share of the run they help in.
		lastUpgrades = result.upgrades;
		lastUpgradesFor = null;
		showUpgrades("BEST UPGRADES FOR THE WHOLE RUN");
		addAchievements(source);
	}

	/** What to wear in every fight, as the difference with the start. */
	private void addFights(CoachData.Source source, RunAdvisor run)
	{
		content.add(header("Waves".equals(source.group) ? "WAVE BY WAVE" : "ROOM BY ROOM"));
		final JPanel list = box();
		final List<Equip> start = GearAdvisor.worn(run.start);
		for (RunAdvisor.Part part : run.parts)
		{
			if (part.now == null)
			{
				continue;
			}
			final Equip weapon = part.now.worn[Equip.WEAPON];
			list.add(text(part.fight.name + ": " + part.choice.toString().toLowerCase(), Color.WHITE, FULL_TEXT - 10));
			final String change = GearAdvisor.worn(part.now).stream().filter(item -> item != weapon && !start.contains(item))
				.map(item -> item.name).collect(Collectors.joining(", "));
			list.add(text(weapon.name + (part.now.spell == null ? "" : ", " + part.now.spell) + (change.isEmpty() ? "" : "<br>Switch to: " + change), SOFT, FULL_TEXT - 10));
		}
		content.add(list);
	}

	private void go(Trip trip)
	{
		going = trip == null ? null : trip.place;
		actions.prepare(trip);
		rebuild();
	}

	/** The 28 slots like they look in the game, with what is missing under it. */
	private void addInventory(CoachData.Source source, GearAdvisor.Setup setup, InventoryAdvisor.Plan plan)
	{
		content.add(header("INVENTORY (" + plan.slots.size() + "/" + InventoryAdvisor.SIZE + ")"));
		final JPanel grid = new JPanel(new GridLayout(0, 4, 2, 2));
		grid.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		grid.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
		final Map<String, Set<String>> stored = new LinkedHashMap<>();
		for (int i = 0; i < InventoryAdvisor.SIZE; i++)
		{
			final JLabel cell = new JLabel();
			cell.setHorizontalAlignment(SwingConstants.CENTER);
			cell.setPreferredSize(new Dimension(36, 32));
			cell.setOpaque(true);
			cell.setBackground(ColorScheme.DARK_GRAY_COLOR);
			if (i < plan.slots.size())
			{
				final InventoryAdvisor.Slot slot = plan.slots.get(i);
				itemManager.getImage(slot.icon, slot.quantity, slot.quantity > 1).addTo(cell);
				final String place = state.kept.get(slot.bankId);
				cell.setToolTipText("<html>" + slot.name + "<br>" + slot.why + (!slot.owned ? "<br>You do not have this" : place == null ? "" : "<br>Now " + place) + "</html>");
				if (slot.owned && place != null)
				{
					stored.computeIfAbsent(place, k -> new LinkedHashSet<>()).add(slot.name);
				}
				if (!slot.owned)
				{
					cell.setBorder(BorderFactory.createLineBorder(BAD));
				}
			}
			grid.add(cell);
		}
		content.add(grid);
		if (plan.nothingFound)
		{
			content.add(text(state.account == Account.ULTIMATE ? "You have none of this with you." : "Open your bank once, so your items are counted.", WARN, FULL_TEXT));
		}
		else if (!plan.missing.isEmpty())
		{
			content.add(text("Missing: " + String.join(", ", plan.missing) + ".", WARN, FULL_TEXT));
		}
		stored.forEach((place, names) -> content.add(text("Now " + place + ": " + String.join(", ", names) + ".", WARN, FULL_TEXT)));
		addTrips(plan);
		if (source.label().equals(going))
		{
			content.add(button("Stop showing in bank", "Shows your whole bank again", () -> go(null)));
		}
		else if (state.account != Account.ULTIMATE)
		{
			content.add(button("Show in bank", "Shows only this gear and inventory each time you open your bank, and warns you when you forget something",
				() -> go(new Trip(source.label(), setup, plan, data.runes))));
		}
		plan.switches.forEach(line -> content.add(text(line, Color.WHITE, FULL_TEXT)));
		if (source.kit.note != null)
		{
			content.add(text(source.kit.note, SOFT, FULL_TEXT));
		}
		if (plan.slots.size() < InventoryAdvisor.SIZE && (source.kit.note == null || !source.kit.note.contains("other slots")))
		{
			content.add(text("The empty slots are for loot, or more of the same.", SOFT, FULL_TEXT));
		}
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

	/** Other weapons the player has for this style, to compare with the best one. */
	private void addNextBest(GearAdvisor gear, GearAdvisor.Setup best)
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
		content.add(header("NEXT BEST WEAPONS YOU HAVE"));
		final JPanel list = box();
		for (GearAdvisor.Setup setup : others)
		{
			final Equip weapon = setup.worn[Equip.WEAPON];
			list.add(itemLine(weapon.id, weapon.name + (setup.style.melee() ? " (" + setup.style.toString().toLowerCase() + ")" : ""),
				String.format(Locale.ENGLISH, "%.0f%%", (setup.dps / best.dps - 1) * 100), WARN));
		}
		content.add(list);
	}

	/** Melee, ranged and magic side by side, with what to choose. */
	private void addStyles(List<StyleAdvisor.Option> options, StyleAdvisor.Option shown)
	{
		content.add(header("WHICH STYLE?"));
		final JPanel buttons = new JPanel(new GridLayout(0, options.size() > 3 ? 2 : 3, 4, 4));
		buttons.setOpaque(false);
		for (StyleAdvisor.Option option : options)
		{
			final JPanel card = box();
			final Color color = color(option.verdict);
			final JPanel line = new JPanel(new BorderLayout(6, 0));
			line.setOpaque(false);
			final JLabel name = new JLabel(option.choice + ": " + option.verdict.text);
			name.setFont(FontManager.getRunescapeSmallFont());
			name.setForeground(color);
			line.add(name, BorderLayout.CENTER);
			if (option.setup != null)
			{
				final JLabel dps = new JLabel(String.format(Locale.ENGLISH, "%.1f", option.dps));
				dps.setFont(FontManager.getRunescapeSmallFont());
				dps.setForeground(color);
				dps.setToolTipText(option.choice == GearAdvisor.Choice.BARRAGE ? "Damage per second on all targets together" : "Damage per second with your best gear for it");
				line.add(dps, BorderLayout.EAST);
			}
			card.add(line);
			if (option.setup != null)
			{
				final String weapon = option.setup.worn[Equip.WEAPON].name;
				card.add(text(option.setup.spell == null ? weapon : weapon + ", " + option.setup.spell, Color.WHITE, FULL_TEXT - 10));
			}
			else if (option.choice == GearAdvisor.Choice.BARRAGE)
			{
				card.add(text("Needs Desert Treasure I, 70 Magic and a staff for Ancient Magicks, such as the ancient staff.", WARN, FULL_TEXT - 10));
			}
			else if (option.verdict == StyleAdvisor.Verdict.NO_AMMO)
			{
				card.add(text("You need at least " + Equip.HANDFUL + " arrows, bolts or javelins that your weapon can fire.", WARN, FULL_TEXT - 10));
			}
			if (option.text != null)
			{
				card.add(text(option.text, SOFT, FULL_TEXT - 10));
			}
			content.add(card);

			final JButton button = button(option.choice.toString(), "Show your setup for this style", () ->
			{
				chosen = option.choice;
				rebuild();
			});
			button.setEnabled(option.setup != null);
			button.setForeground(option == shown ? ColorScheme.BRAND_ORANGE : Color.WHITE);
			buttons.add(button);
		}
		content.add(buttons);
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
				return BAD;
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
		showUpgrades("BEST UPGRADES HERE");
	}

	/** Open goals and other strong items. */
	private Map<String, Equip> candidates()
	{
		final Map<String, Equip> candidates = new HashMap<>(state.goalGear);
		// Some goals are in both lists; the other one knows that they are quick to get.
		candidates.values().removeIf(item -> state.extraGear.values().stream().anyMatch(extra -> extra.id == item.id));
		candidates.putAll(state.extraGear);
		return candidates;
	}

	private void showUpgrades(String title)
	{
		final Map<String, String> where = new HashMap<>();
		final Set<String> quick = new HashSet<>();
		state.goalGear.forEach((id, item) -> data.goals.stream().filter(goal -> goal.id.equals(id)).findFirst().ifPresent(goal ->
		{
			final CoachData.Source from = goal.source == null ? null : data.place(goal.source);
			where.put(item.name, from != null ? from.name : goal.where);
		}));
		for (CoachData.Extra extra : data.extras)
		{
			final Equip item = state.extraGear.get(extra.name);
			if (item != null)
			{
				where.put(item.name, extra.where);
				if (extra.quick)
				{
					quick.add(item.name);
				}
			}
		}
		final List<GearAdvisor.Upgrade> upgrades = lastUpgrades;
		final List<GearAdvisor.Upgrade> fast = upgrades.stream().filter(u -> quick.contains(u.name)).limit(3).collect(Collectors.toList());
		final List<GearAdvisor.Upgrade> strong = upgrades.stream().filter(u -> !fast.contains(u)).limit(6).collect(Collectors.toList());
		addUpgrades("QUICK UPGRADES", fast, where);
		addUpgrades(title, strong, where);
	}

	private void addUpgrades(String name, List<GearAdvisor.Upgrade> upgrades, Map<String, String> where)
	{
		if (!upgrades.isEmpty())
		{
			content.add(header(name));
			final JPanel up = box();
			for (GearAdvisor.Upgrade upgrade : upgrades)
			{
				addUpgrade(up, upgrade);
				final String from = where.get(upgrade.name);
				if (from != null && !upgrade.owned)
				{
					up.add(text("From " + from + (from.endsWith(".") ? "" : "."), SOFT, FULL_TEXT - 10));
				}
			}
			content.add(up);
		}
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
		content.add(header("COMBAT ACHIEVEMENTS (" + (all.size() - open.size()) + "/" + all.size() + ")"));
		if (open.isEmpty())
		{
			content.add(text("All done here!", GOOD, FULL_TEXT));
			return;
		}
		final JPanel list = box();
		for (Achievement task : open.subList(0, Math.min(5, open.size())))
		{
			list.add(text(task.name + " (" + Achievement.TIERS[task.tier].toLowerCase() + ")", Color.WHITE, FULL_TEXT - 10));
			list.add(text(task.description, SOFT, FULL_TEXT - 10));
		}
		if (open.size() > 5)
		{
			list.add(text("And " + (open.size() - 5) + " more.", SOFT, FULL_TEXT - 10));
		}
		content.add(list);
	}

	/** How long the supplies last, and what to make first. */
	private void addTrips(InventoryAdvisor.Plan plan)
	{
		if (plan.trips < 0 || plan.nothingFound || state.account == Account.ULTIMATE)
		{
			// Without a bank there is only what the player has with him.
			return;
		}
		content.add(text(plan.trips == 0 ? "Not enough " + plan.first + " for a full trip." : "Supplies for " + (plan.trips > 99 ? "more than 99" : "about " + plan.trips)
			+ (plan.trips == 1 ? " trip" : " trips") + ". First to run out: " + plan.first + ".", plan.trips < FEW_TRIPS ? WARN : GOOD, FULL_TEXT));
		if (plan.trips < FEW_TRIPS && plan.make != null)
		{
			content.add(text(plan.make, SOFT, FULL_TEXT));
		}
	}

	private InventoryAdvisor.Plan inventory(GearAdvisor gear, CoachData.Source source, GearAdvisor.Choice choice, GearAdvisor.Setup setup)
	{
		final SpecialAdvisor.Plan specials = new SpecialAdvisor(gear, effects, source.target, setup).plan(gear.wearable(state.gear));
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
				addTrips(new InventoryAdvisor(data, state, source, run.parts.get(0).choice, run.start).plan(run));
			}
			return;
		}
		final StyleAdvisor.Option best = StyleAdvisor.first(StyleAdvisor.compare(state, source));
		if (best != null)
		{
			addTrips(inventory(new GearAdvisor(state, source, best.choice), source, best.choice, best.setup));
		}
	}

	private void addUpgrade(JPanel list, GearAdvisor.Upgrade upgrade)
	{
		list.add(itemLine(upgrade.icon, upgrade.name, String.format(Locale.ENGLISH, "+%.0f%%", upgrade.percent), upgrade.needs.isEmpty() ? GOOD : WARN));
		if (upgrade.special)
		{
			list.add(text("For its special attack.", SOFT, FULL_TEXT - 10));
		}
		if (!upgrade.needs.isEmpty())
		{
			list.add(text((upgrade.owned ? "You have it, but you" : "You") + " cannot use it yet: needs " + upgrade.needs + ".", BAD, FULL_TEXT - 10));
		}
	}

	/** What to open the fight with. */
	private void addSpecials(GearAdvisor gear, CoachData.Source source, GearAdvisor.Setup setup)
	{
		final SpecialAdvisor.Plan plan = new SpecialAdvisor(gear, effects, source.target, setup).plan(gear.wearable(state.gear));
		if (plan == null)
		{
			return;
		}
		content.add(header("SPECIAL ATTACKS TO OPEN WITH"));
		final JPanel list = box();
		for (int i = 0; i < plan.weapons.size(); i++)
		{
			final Equip weapon = plan.weapons.get(i);
			list.add(itemLine(weapon.id, weapon.name, plan.times.get(i) + "x", GOOD));
			list.add(text(effects.of(weapon.key).special, SOFT, FULL_TEXT - 10));
		}
		content.add(list);
		content.add(text(String.format(Locale.ENGLISH, "With full energy this is worth about %.0f damage, in this order.", plan.gain), GOOD, FULL_TEXT));
	}

	private void addCombos(GearAdvisor.Setup setup, List<Equip> usable)
	{
		final List<ItemEffects.Match> combos = effects.combos(setup, usable);
		if (combos.isEmpty())
		{
			return;
		}
		content.add(header("WORKS WELL TOGETHER"));
		final JPanel list = box();
		for (ItemEffects.Match combo : combos)
		{
			list.add(text(combo.text, combo.worn ? GOOD : Color.WHITE, FULL_TEXT - 10));
			if (combo.missing != null)
			{
				list.add(text("Still needed: " + combo.missing + ".", WARN, FULL_TEXT - 10));
			}
		}
		content.add(list);
	}

	/** A line with where an item is, when it is not in the bank. */
	private void addPlace(JPanel list, int id)
	{
		final String place = state.kept.get(id);
		if (place != null)
		{
			list.add(text("Now " + place + ".", WARN, FULL_TEXT - 10));
		}
	}

	private JPanel itemLine(int id, String name, String right, Color color)
	{
		final JPanel line = new JPanel(new BorderLayout(6, 0));
		line.setOpaque(false);
		final JLabel icon = new JLabel();
		icon.setPreferredSize(new Dimension(36, 32));
		itemManager.getImage(id).addTo(icon);
		line.add(icon, BorderLayout.WEST);
		line.add(text(name, Color.WHITE, right == null ? WIDE_TEXT : NARROW_TEXT - 10), BorderLayout.CENTER);
		if (right != null)
		{
			final JLabel label = new JLabel(right);
			label.setFont(FontManager.getRunescapeSmallFont());
			label.setForeground(color);
			line.add(label, BorderLayout.EAST);
		}
		return line;
	}

	private void fillSlayer()
	{
		final SlayerAdvisor slayer = new SlayerAdvisor(data, state);
		content.add(text("Slayer points: " + state.slayerPoints, SOFT, FULL_TEXT));
		if (state.slayerTask == null)
		{
			content.add(text("You have no task right now.", Color.WHITE, FULL_TEXT));
		}
		else
		{
			final SlayerAdvisor.Advice now = slayer.advise(state.slayerTask);
			content.add(header("YOUR TASK"));
			final JPanel task = box();
			task.add(text(state.slayerLeft + " " + state.slayerTask, Color.WHITE, FULL_TEXT - 10));
			task.add(text(now.text, color(now.verdict), FULL_TEXT - 10));
			content.add(task);
			for (Place place : placesFor(state.slayerTask))
			{
				content.add(button("Gear: " + place, "Your best setup for this", () -> showGear(place.source.id)));
			}
		}
		addMasters();
		addTasks("BEST FOR YOUR GOALS", slayer.with(SlayerAdvisor.Verdict.DO), GOOD, "Do it, for");
		addTasks("WORTH BLOCKING", slayer.with(SlayerAdvisor.Verdict.BLOCK), BAD, "");
		addTasks("WORTH SKIPPING", slayer.with(SlayerAdvisor.Verdict.SKIP), WARN, "");
		addTasks("ALSO GOOD", slayer.with(SlayerAdvisor.Verdict.DO).stream()
			.filter(advice -> !advice.text.startsWith("Do it, for")).collect(Collectors.toList()), GOOD, "");
		content.add(text(state.combatLevel() < MANY_TASKS ? "Do every task you get for now. More tasks to look for or to skip show up here from about combat level " + MANY_TASKS + "."
			: "The list changes with your open goals.", ColorScheme.MEDIUM_GRAY_COLOR, FULL_TEXT));
	}

	private void addMasters()
	{
		final SlayerPoints points = new SlayerPoints(data, state);
		content.add(header("SLAYER MASTERS"));
		final JPanel list = box();
		list.add(text(points.next(), GOOD, FULL_TEXT - 10));
		for (CoachData.Master master : data.masters)
		{
			final String missing = points.missing(master);
			if (!missing.isEmpty())
			{
				// What he is like only matters once you can go there.
				final JLabel later = text(points.name(master) + ": needs " + missing + ".", SOFT, FULL_TEXT - 10);
				later.setToolTipText("<html><body style='width:200px'>" + points.describe(master) + "</body></html>");
				list.add(later);
				continue;
			}
			list.add(text(points.name(master) + (master == points.master() ? " (best for you now)" : ""), Color.WHITE, FULL_TEXT - 10));
			list.add(text(points.describe(master), SOFT, FULL_TEXT - 10));
		}
		content.add(list);
		final Suggestion place = new Suggestion();
		place.title = points.name(points.master());
		place.map = points.master().map;
		content.add(button("Route to " + place.title, "Show or hide it on the world map, with a route when you have the Shortest Path plugin", () -> actions.showOnMap(place)));
	}

	private void addTasks(String name, List<SlayerAdvisor.Advice> all, Color color, String start)
	{
		final List<SlayerAdvisor.Advice> tasks = all.stream().filter(advice -> advice.text.startsWith(start)).collect(Collectors.toList());
		if (tasks.isEmpty())
		{
			return;
		}
		content.add(header(name));
		final JPanel list = box();
		for (SlayerAdvisor.Advice advice : tasks)
		{
			final JLabel line = text(advice.task, color, FULL_TEXT - 10);
			line.setToolTipText("<html><body style='width:200px'>" + advice.text + "</body></html>");
			list.add(line);
			if (!start.isEmpty())
			{
				list.add(text(advice.text.substring(start.length() + 2), SOFT, FULL_TEXT - 10));
			}
		}
		content.add(list);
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

		content.add(header("SINCE " + week.monday.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)).toUpperCase()));
		final Map<String, Integer> gained = new HashMap<>();
		week.xp.forEach((skill, xp) -> gained.put(skill, state.xp.getOrDefault(skill, xp) - xp));
		final long total = gained.values().stream().mapToLong(Integer::longValue).sum();
		final int levels = week.xp.entrySet().stream()
			.mapToInt(e -> state.level(e.getKey()) - Advisor.levelFor(e.getValue())).sum();
		final JPanel sums = box();
		sums.add(text(String.format(Locale.ENGLISH, "%,d XP", total), Color.WHITE, FULL_TEXT - 10));
		sums.add(text(levels + (levels == 1 ? " level" : " levels"), Color.WHITE, FULL_TEXT - 10));
		content.add(sums);

		final List<String> skills = gained.entrySet().stream()
			.filter(e -> e.getValue() > 0)
			.sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
			.limit(6)
			.map(e -> String.format(Locale.ENGLISH, "%s: %,d XP", Advisor.skillName(e.getKey()), e.getValue()))
			.collect(Collectors.toList());
		addLines("MOST TRAINED", skills, SOFT);
		addLines("GOALS REACHED", week.reached(state, data.goals).stream()
			.map(goal -> goal.name).collect(Collectors.toList()), GOOD);
		if (week.needsBank(data.goals))
		{
			content.add(text("Open your bank to keep track of the goals you reach this week.", SOFT, FULL_TEXT));
		}
		addLines("KILLS", data.sources.stream()
			.filter(source -> week.kills.containsKey(source.id) && state.killCounts.getOrDefault(source.id, 0) > week.kills.get(source.id))
			.map(source -> source.name + ": " + (state.killCounts.get(source.id) - week.kills.get(source.id)))
			.collect(Collectors.toList()), SOFT);
		addGoalProgress(week);
	}

	/** Shows how much closer the goals of the player are than on Monday. */
	private void addGoalProgress(Week week)
	{
		final List<String> goals = state.goals();
		if (goals.isEmpty())
		{
			content.add(text("Set a goal to see how much closer you get each week.", ColorScheme.MEDIUM_GRAY_COLOR, FULL_TEXT));
			return;
		}
		for (String key : goals)
		{
			final Advisor.Need now = advisor.need(key, state, state.xp);
			if (now != null)
			{
				addProgress(now, advisor.need(key, state, week.xp).xp - now.xp);
			}
		}
	}

	private void addProgress(Advisor.Need now, int less)
	{
		content.add(header("YOUR GOAL: " + now.name.toUpperCase()));
		final JPanel goal = box();
		if (now.done)
		{
			goal.add(text("You have reached this one!", GOOD, FULL_TEXT - 10));
			content.add(goal);
			return;
		}
		if (now.xp > 0)
		{
			goal.add(text(String.format(Locale.ENGLISH, "%,d XP to go, %,d less than on Monday.", now.xp, less), Color.WHITE, FULL_TEXT - 10));
		}
		if (now.quests > 0)
		{
			goal.add(text(now.quests + (now.quests == 1 ? " quest" : " quests") + " to go.", Color.WHITE, FULL_TEXT - 10));
		}
		if (now.tasks != null)
		{
			goal.add(text(now.tasks + ".", Color.WHITE, FULL_TEXT - 10));
		}
		if (now.combat > 0)
		{
			goal.add(text("Train combat to level " + now.combat + "; you have " + state.combatLevel() + ".", Color.WHITE, FULL_TEXT - 10));
		}
		if (now.ready)
		{
			goal.add(text("Everything is ready. Go get it!", GOOD, FULL_TEXT - 10));
		}
		content.add(goal);
	}

	private void addLines(String name, List<String> lines, Color color)
	{
		if (!lines.isEmpty())
		{
			content.add(header(name));
			final JPanel list = box();
			lines.forEach(line -> list.add(text(line, color, FULL_TEXT - 10)));
			content.add(list);
		}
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
		return path != null ? "the way to " + advisor.name(path) : view == View.GEAR ? "gear for " + ((Place) placeBox.getSelectedItem()).source.label()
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

	private static JLabel header(String name)
	{
		final JLabel label = new JLabel(name);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(SOFT);
		label.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
		return label;
	}

	private static JLabel text(String text, Color color, int width)
	{
		final JLabel label = new JLabel("<html><body style='width:" + width + "px'>" + text + "</body></html>");
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		return label;
	}

	private static JButton button(String name, String tooltip, Runnable action)
	{
		final JButton button = new JButton(name);
		button.setFont(FontManager.getRunescapeSmallFont());
		button.setMargin(new Insets(2, 2, 2, 2));
		button.setFocusable(false);
		button.setToolTipText(tooltip);
		button.addActionListener(e -> action.run());
		return button;
	}
}
