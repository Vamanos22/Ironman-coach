package com.ironmancoach;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Insets;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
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
	private static final int GOAL_TEXT = 118;
	private static final int PER_LIST = 4;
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
		HALF_HOUR("I have 30 minutes", 30),
		THREE_QUARTERS("I have 45 minutes", 45),
		HOUR("I have 1 hour", 60),
		TWO_HOURS("I have 2 hours", 120),
		THREE_HOURS("I have 3 hours", 180);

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
	/** The choices that belong to the view that is open. */
	private final JPanel controls = new JPanel(new DynamicGridLayout(0, 1, 0, 3));
	private final JPanel content = new JPanel(new DynamicGridLayout(0, 1, 0, 5));
	private final Map<View, JButton> viewButtons = new EnumMap<>(View.class);
	private final JComboBox<Place> placeBox = new JComboBox<>();
	private final JComboBox<String> groupBox = new JComboBox<>(new String[]{"Bosses", "Raids", "Waves", "Slayer", "Minigames"});
	private final List<Place> places = new ArrayList<>();
	private View view = View.NOW;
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

		final JPanel views = new JPanel(new GridLayout(1, 0, 3, 0));
		views.setOpaque(false);
		for (View v : View.values())
		{
			final JButton button = button(v.label, null, () -> show(v));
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
		if (active)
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
		viewButtons.forEach((v, button) -> button.setForeground(v == view ? ColorScheme.BRAND_ORANGE : Color.WHITE));
		controls.removeAll();
		if (view == View.NOW)
		{
			controls.add(modeBox);
			controls.add(timeBox);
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
		if (state != null)
		{
			content.add(button("Report wrong info", "Opens a form on GitHub, where you see it before you send it", () -> report(page(), null)));
		}
		content.revalidate();
		content.repaint();
	}

	private void fill()
	{
		addNow();
		findDamage();

		final List<Suggestion> all = advisor.advise(state, (Mode) modeBox.getSelectedItem());
		final List<Suggestion> playable = all.stream()
			.filter(s -> s.type != Suggestion.Type.LOCKED)
			.collect(Collectors.toList());
		addGoals(all);
		if (playable.isEmpty())
		{
			content.add(text("Nothing found for this choice.", SOFT, FULL_TEXT));
		}
		else
		{
			addPlan(playable.get(0));
			content.add(header("DO THIS NOW"));
			content.add(card(playable.get(0), true));
			addSupplies(playable.get(0));
			final List<Suggestion> rest = playable.subList(1, playable.size());
			addList("ITEMS TO GO FOR", rest, Suggestion.Type.ITEM);
			addList("QUESTS YOU CAN DO NOW", rest, Suggestion.Type.QUEST);
			addList("DIARIES YOU CAN DO NOW", rest, Suggestion.Type.DIARY);
			addList("SKILLS TO TRAIN", rest, Suggestion.Type.SKILL);
		}
		addList("NOT READY YET", all, Suggestion.Type.LOCKED);

		addHidden();
		content.add(text("Every list starts with the best one. Right-click a card for more. Times are averages; drops can take much longer." + forAccount(), ColorScheme.MEDIUM_GRAY_COLOR, FULL_TEXT));
	}

	/** What is different in the advice for this kind of account, or an empty text. */
	private String forAccount()
	{
		return state.account == Account.ULTIMATE ? "<br>You are an ultimate ironman: the times are for players with a bank, so most things take longer for you."
			: state.account.isHardcore() ? "<br>You are a hardcore ironman: fights wait until you have every recommended level, and the Wilderness comes last." : "";
	}

	/** What the player has hidden, to bring back one by one or all at once. */
	private void addHidden()
	{
		final List<String> hidden = state.hidden.stream().filter(key -> advisor.title(key, state) != null)
			.sorted(Comparator.comparing(key -> advisor.title(key, state))).collect(Collectors.toList());
		if (hidden.isEmpty())
		{
			return;
		}
		content.add(button(showHidden ? "Close the hidden list" : hidden.size() + " hidden", "See what you have hidden, and bring it back", () ->
		{
			showHidden = !showHidden;
			rebuild();
		}));
		if (!showHidden)
		{
			return;
		}
		final JPanel list = box();
		for (String key : hidden)
		{
			final Integer level = state.hiddenUntil.get(key);
			final JPanel row = new JPanel(new BorderLayout(4, 0));
			row.setOpaque(false);
			row.add(text(advisor.title(key, state) + (level == null ? "" : ", until level " + level), SOFT, HIDDEN_TEXT), BorderLayout.CENTER);
			row.add(button("Show", "Bring this one back", () -> actions.unhide(key)), BorderLayout.EAST);
			list.add(row);
		}
		content.add(list);
		if (hidden.size() > 1)
		{
			content.add(button("Bring back all " + hidden.size(), "Bring back everything you have hidden", actions::unhideAll));
		}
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

	/** The goals of the player in his own order, with what is next for each of them. */
	private void addGoals(List<Suggestion> all)
	{
		final List<String> goals = state.goals();
		if (goals.isEmpty())
		{
			return;
		}
		content.add(header(goals.size() == 1 ? "YOUR GOAL" : "YOUR GOALS"));
		for (String key : goals)
		{
			final String name = advisor.name(key);
			if (name != null)
			{
				final Suggestion now = all.stream().filter(s -> s.key.equals(key)).findFirst()
					.orElse(all.stream().filter(s -> s.type != Suggestion.Type.SKILL && s.also.stream().anyMatch(title -> title.startsWith(name))).findFirst().orElse(null));
				content.add(goal(key, name, now, key.equals(state.pinned)));
			}
		}
	}

	private JPanel goal(String key, String name, Suggestion now, boolean first)
	{
		final JPanel row = new JPanel(new BorderLayout(6, 4));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, first ? GOOD : ColorScheme.MEDIUM_GRAY_COLOR),
			BorderFactory.createEmptyBorder(4, 6, 4, 6)));
		final JPanel lines = new JPanel(new DynamicGridLayout(0, 1, 0, 3));
		lines.setOpaque(false);
		final JLabel title = text(name, Color.WHITE, GOAL_TEXT);
		title.setFont(FontManager.getRunescapeFont());
		lines.add(title);
		if (advisor.isReached(key, state))
		{
			lines.add(text("You have reached this one!", GOOD, GOAL_TEXT));
		}
		else if (now != null)
		{
			// Everything that is missing for the first one, and only the start of it for the others.
			final int most = first ? 5 : 1;
			now.missing.stream().limit(most).forEach(line -> lines.add(text("Missing: " + line, BAD, GOAL_TEXT)));
			if (now.missing.size() > most)
			{
				lines.add(text("and " + (now.missing.size() - most) + " more", BAD, GOAL_TEXT));
			}
			if (now.costs != null)
			{
				lines.add(text(now.costs, now.earn == null ? Color.WHITE : WARN, GOAL_TEXT));
			}
			if (now.type == Suggestion.Type.QUEST)
			{
				lines.add(text("You can do it now.", GOOD, GOAL_TEXT));
			}
			else if (now.skill != null)
			{
				lines.add(text("Now from " + now.title.substring(name.length() + 1) + ".", SOFT, GOAL_TEXT));
			}
			addTime(lines, now, GOAL_TEXT);
			row.setToolTipText(tooltip(now, does(now)));
			row.setComponentPopupMenu(menu(now));
		}
		row.add(lines, BorderLayout.CENTER);
		final JPanel buttons = new JPanel(new GridLayout(1, 0, 3, 0));
		buttons.setOpaque(false);
		if (!first)
		{
			buttons.add(small("^", "Put this goal first", () -> actions.first(key)));
		}
		buttons.add(small("x", "No longer my goal", () -> actions.pin(key)));
		final JPanel corner = new JPanel(new BorderLayout());
		corner.setOpaque(false);
		corner.add(buttons, BorderLayout.NORTH);
		row.add(corner, BorderLayout.EAST);
		return row;
	}

	private static JButton small(String name, String tooltip, Runnable action)
	{
		final JButton button = button(name, tooltip, action);
		button.setPreferredSize(new Dimension(18, 18));
		return button;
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
		content.add(header("YOUR PLAN"));
		final JPanel plan = box();
		for (SessionPlanner.Block block : SessionPlanner.plan(state.runs, main.title, minutes, Instant.now().getEpochSecond()))
		{
			plan.add(text(block.minutes + " min: " + block.what, block.what.equals(main.title) ? Color.WHITE : GOOD, FULL_TEXT - 10));
		}
		content.add(plan);
	}

	private void addList(String name, List<Suggestion> suggestions, Suggestion.Type type)
	{
		final List<Suggestion> picked = suggestions.stream()
			.filter(s -> s.type == type && (type != Suggestion.Type.LOCKED || !state.isGoal(s.key)))
			.limit(PER_LIST)
			.collect(Collectors.toList());
		if (!picked.isEmpty())
		{
			content.add(header(name));
			picked.forEach(s -> content.add(card(s, false)));
		}
	}

	private JPanel card(Suggestion s, boolean main)
	{
		final boolean goal = state.isGoal(s.key);
		final JPanel card = new JPanel(new BorderLayout(6, 4));
		card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, main || goal ? 3 : 0, 0, 0, main ? ColorScheme.BRAND_ORANGE : GOOD),
			BorderFactory.createEmptyBorder(6, 6, 6, 6)));

		final JLabel icon = new JLabel();
		icon.setPreferredSize(new Dimension(36, 32));
		icon.setVerticalAlignment(SwingConstants.TOP);
		icon.setHorizontalAlignment(SwingConstants.CENTER);
		setIcon(icon, s);
		card.add(icon, BorderLayout.WEST);

		final JPanel lines = new JPanel(new DynamicGridLayout(0, 1, 0, 3));
		lines.setOpaque(false);
		final int width = main ? WIDE_TEXT : NARROW_TEXT;
		final JLabel title = text(s.title + (goal ? " (goal)" : ""), main ? ColorScheme.BRAND_ORANGE : Color.WHITE, width);
		title.setFont(main ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeFont());
		lines.add(title);
		if (main)
		{
			addDetails(lines, s);
			final String does = does(s);
			if (!does.isEmpty())
			{
				lines.add(text(does, SOFT, WIDE_TEXT));
			}
		}
		else
		{
			addSummary(lines, s);
		}
		addTime(lines, s, width);
		card.add(lines, BorderLayout.CENTER);

		final JPopupMenu menu = menu(s);
		card.setComponentPopupMenu(menu);
		if (main)
		{
			final JPanel buttons = new JPanel(new GridLayout(0, 2, 4, 4));
			buttons.setOpaque(false);
			final boolean gear = hasGear(s.source);
			if (gear)
			{
				buttons.add(button(gearLabel(s.source), "Your best setup for this", () -> showGear(s.source)));
			}
			buttons.add(button("Wiki", "Open on the OSRS Wiki", () -> openWiki(s)));
			final JButton map = button("Map", "Show or hide it on the world map", () -> actions.showOnMap(s));
			map.setEnabled(s.map != null);
			buttons.add(map);
			final JButton set = button(goal ? "Unset goal" : "Set goal", goal || full() == null ? "Your goals come first" : full(), () -> actions.pin(s.key));
			set.setEnabled(goal || full() == null);
			buttons.add(set);
			buttons.add(button("Hide", hideTip(s), () -> actions.hide(s)));
			card.add(buttons, BorderLayout.SOUTH);
		}
		else
		{
			card.setToolTipText(tooltip(s, does(s)));
			final JButton hide = small("x", hideTip(s), () -> actions.hide(s));
			final JPanel corner = new JPanel(new BorderLayout());
			corner.setOpaque(false);
			corner.add(hide, BorderLayout.NORTH);
			card.add(corner, BorderLayout.EAST);
			if (s.type == Suggestion.Type.LOCKED && !goal)
			{
				final JButton set = button("Make this my goal", full() == null ? "Puts what is missing first" : full(), () -> actions.pin(s.key));
				set.setEnabled(full() == null);
				card.add(set, BorderLayout.SOUTH);
			}
		}
		return card;
	}

	private static void addDetails(JPanel lines, Suggestion s)
	{
		lines.add(text(s.where, Color.WHITE, WIDE_TEXT));
		lines.add(text(s.why, SOFT, WIDE_TEXT));
		if (s.together != null)
		{
			lines.add(text(s.together, GOOD, WIDE_TEXT));
		}
		if (!s.also.isEmpty())
		{
			lines.add(text((s.type == Suggestion.Type.SKILL ? "Or: " : "Also from here: ") + String.join(s.type == Suggestion.Type.SKILL ? ". Or: " : ", ", s.also) + ".", SOFT, WIDE_TEXT));
		}
		s.materials.forEach(line -> lines.add(text("- " + line, Color.WHITE, WIDE_TEXT)));
		s.gathering.forEach(line -> lines.add(text(line + ".", SOFT, WIDE_TEXT)));
		if (s.rest != null)
		{
			lines.add(text(HAS_LEVELS_AND_QUESTS, GOOD, WIDE_TEXT));
		}
		if (s.checked && s.advised.isEmpty() && s.waiting == null)
		{
			lines.add(text("You meet the requirements.", GOOD, WIDE_TEXT));
		}
		else if (s.checked && !s.advised.isEmpty())
		{
			lines.add(text("You can do this, but recommended first: " + String.join(", ", s.advised) + ".", WARN, WIDE_TEXT));
		}
		if (s.risk != null)
		{
			lines.add(text(s.risk, s.safe ? GOOD : BAD, WIDE_TEXT));
		}
		if (s.tip != null)
		{
			lines.add(text(s.tip, SOFT, WIDE_TEXT));
		}
		if (s.kills != null)
		{
			lines.add(text(s.kills + ".", SOFT, WIDE_TEXT));
		}
		if (s.saved != null)
		{
			lines.add(text(s.saved, Color.WHITE, WIDE_TEXT));
		}
		if (s.costs != null)
		{
			lines.add(text(s.earn == null ? s.costs : s.costs + " " + s.earn, s.earn == null ? Color.WHITE : WARN, WIDE_TEXT));
		}
	}

	private static void addSummary(JPanel lines, Suggestion s)
	{
		if (s.type == Suggestion.Type.SKILL || s.type == Suggestion.Type.ITEM)
		{
			lines.add(text(s.where, SOFT, NARROW_TEXT));
		}
		if (s.reason != null)
		{
			lines.add(text(s.reason, SOFT, NARROW_TEXT));
		}
		if (s.together != null)
		{
			lines.add(text(s.together, GOOD, NARROW_TEXT));
		}
		if (s.saved != null)
		{
			lines.add(text(s.saved, Color.WHITE, NARROW_TEXT));
		}
		if (s.costs != null)
		{
			// Where to get the coins is in the tooltip.
			lines.add(text(s.costs, s.earn == null ? Color.WHITE : WARN, NARROW_TEXT));
		}
		if (s.type == Suggestion.Type.DIARY)
		{
			// The reward tells diaries apart; what to do for them is the same for all, until only that is left.
			lines.add(text(s.why.substring(0, s.why.indexOf('.') + 1), SOFT, NARROW_TEXT));
			lines.add(text(s.kills == null ? s.where : s.kills + ".", s.kills == null ? GOOD : Color.WHITE, NARROW_TEXT));
			if (s.rest != null)
			{
				lines.add(text(HAS_LEVELS_AND_QUESTS, GOOD, NARROW_TEXT));
			}
			if (s.rest != null && !s.rest.isEmpty())
			{
				lines.add(text(s.rest, SOFT, NARROW_TEXT));
			}
		}
		s.materials.forEach(line -> lines.add(text("- " + line, Color.WHITE, NARROW_TEXT)));
		if (!s.also.isEmpty() && s.type == Suggestion.Type.ITEM)
		{
			lines.add(text("+ " + s.also.size() + " more from here", SOFT, NARROW_TEXT));
		}
		s.missing.stream().limit(5).forEach(line -> lines.add(text("Missing: " + line, BAD, NARROW_TEXT)));
		if (s.missing.size() > 5)
		{
			lines.add(text("and " + (s.missing.size() - 5) + " more", BAD, NARROW_TEXT));
		}
		if (!s.advised.isEmpty())
		{
			lines.add(text("Recommended first: " + s.advised.size(), WARN, NARROW_TEXT));
		}
		if (s.type != Suggestion.Type.LOCKED && s.risk != null && !s.safe)
		{
			lines.add(text(s.risk, BAD, NARROW_TEXT));
		}
		else if (s.type != Suggestion.Type.LOCKED && s.wild)
		{
			lines.add(text("In the Wilderness: other players can attack you.", WARN, NARROW_TEXT));
		}
	}

	private void addTime(JPanel lines, Suggestion s, int width)
	{
		if (s.waiting != null)
		{
			lines.add(text(s.waiting, WARN, width));
		}
		else if (s.type != Suggestion.Type.LOCKED && modeBox.getSelectedItem() != Mode.QUICK)
		{
			lines.add(text(time(s.hours) + (s.ownPace ? " at your pace" : s.gearPace ? " with your gear (estimate)" : s.wikiPace ? " (wiki)" : " (estimate)"), GOOD, width));
		}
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

	private static String tooltip(Suggestion s, String does)
	{
		final StringBuilder html = new StringBuilder("<html><body style='width:220px'>").append(s.where).append("<br><br>").append(s.why);
		if (!does.isEmpty())
		{
			html.append("<br><br>").append(does);
		}
		appendList(html, s.type == Suggestion.Type.SKILL ? "Other ways" : "Also from here", s.also);
		appendList(html, "What you still need", s.gathering);
		appendList(html, "Missing", s.missing);
		appendList(html, "Recommended first", s.advised);
		if (s.risk != null)
		{
			html.append("<br><br>").append(s.risk);
		}
		if (s.kills != null)
		{
			html.append("<br><br>").append(s.kills).append('.');
		}
		if (s.saved != null)
		{
			html.append("<br><br>").append(s.saved);
		}
		if (s.costs != null)
		{
			html.append("<br><br>").append(s.costs).append(s.earn == null ? "" : " " + s.earn);
		}
		if (s.together != null)
		{
			html.append("<br><br>").append(s.together);
		}
		if (s.tip != null)
		{
			html.append("<br><br>").append(s.tip);
		}
		return html.append("</body></html>").toString();
	}

	private static void appendList(StringBuilder html, String name, List<String> list)
	{
		if (!list.isEmpty())
		{
			html.append("<br><br>").append(name).append(":<br>- ").append(String.join("<br>- ", list));
		}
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
		addItem(menu, "Open on the OSRS Wiki", () -> openWiki(s));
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

	private void setIcon(JLabel label, Suggestion s)
	{
		if (s.icon > 0)
		{
			itemManager.getImage(s.icon).addTo(label);
			return;
		}
		if (s.skill != null)
		{
			label.setIcon(new ImageIcon(skillIconManager.getSkillImage(Skill.valueOf(s.skill))));
			return;
		}
		label.setText("Q");
		label.setFont(FontManager.getRunescapeBoldFont());
		label.setForeground(new Color(0, 180, 216));
	}

	private static void openWiki(Suggestion s)
	{
		final String query = URLEncoder.encode(s.wiki, StandardCharsets.UTF_8);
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
		return view == View.GEAR ? "gear for " + ((Place) placeBox.getSelectedItem()).source.label()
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
