package com.ironmancoach;

import java.util.List;
import java.util.stream.Collectors;

/** What to do with a Slayer task, from the goals that are still open and how good the task is in general. */
class SlayerAdvisor
{
	private static final int SKIP_POINTS = 30;

	enum Verdict
	{
		DO, FINE, SKIP, BLOCK
	}

	static class Advice
	{
		String task;
		Verdict verdict;
		String text;
		/** The reason alone, and what skipping or blocking takes or an empty text. */
		String why;
		String cost = "";
		/** True when it is for something the player still wants. */
		boolean goal;
	}

	private final CoachData data;
	private final PlayerState state;

	SlayerAdvisor(CoachData data, PlayerState state)
	{
		this.data = data;
		this.state = state;
	}

	Advice advise(String task)
	{
		final Advice advice = new Advice();
		advice.task = task;
		final String name = task.toLowerCase();
		final List<String> wanted = goals(name);
		final CoachData.Task known = data.tasks.stream().filter(t -> name.contains(t.match)).findFirst().orElse(null);
		if (!wanted.isEmpty())
		{
			advice.verdict = Verdict.DO;
			advice.why = "For: " + String.join(", ", wanted) + "." + (known != null && known.barrage ? " You can use Ice Barrage." : "");
			advice.text = "Do it, f" + advice.why.substring(1);
			advice.goal = true;
		}
		else if (known == null)
		{
			advice.verdict = Verdict.FINE;
			advice.why = "No strong opinion on this one.";
			advice.text = advice.why;
		}
		else
		{
			advice.verdict = Verdict.valueOf(known.verdict);
			advice.why = known.why + (known.barrage && !known.why.contains("arrage") ? " You can use Ice Barrage." : "");
			advice.cost = cost(advice.verdict).trim();
			advice.text = (advice.why + " " + advice.cost).trim();
		}
		return advice;
	}

	private String cost(Verdict verdict)
	{
		final CoachData.Master master = data.masters.stream().filter(m -> m.id == state.slayerMaster).findFirst().orElse(new SlayerPoints(data, state).master());
		if (verdict == Verdict.BLOCK)
		{
			return state.slayerPoints >= master.block ? " Blocking costs " + master.block + " points with " + new SlayerPoints(data, state).name(master) + "; you have " + state.slayerPoints + "."
				: " You need " + master.block + " points to block it.";
		}
		if (verdict == Verdict.SKIP)
		{
			final int skip = master.skip > 0 ? master.skip : SKIP_POINTS;
			return state.slayerPoints >= skip ? " Skipping costs " + skip + " points; you have " + state.slayerPoints + "."
				: master.skip > 0 ? " You need " + skip + " points to skip a task from " + master.name + ", and Turael cannot replace it."
				: " Too few points to skip; Turael can give you another task, but then your row starts again.";
		}
		return "";
	}

	/** Known tasks with this verdict that this account can get. */
	List<Advice> with(Verdict verdict)
	{
		return data.tasks.stream()
			.filter(task -> state.level("SLAYER") >= task.level && state.combatLevel() >= task.combat && (task.quest == null || state.finishedQuests.contains(task.quest) || task.started && state.startedQuests.contains(task.quest)))
			.filter(task -> Advisor.orEmpty(task.skills).entrySet().stream().allMatch(e -> state.level(e.getKey()) >= e.getValue()))
			.map(task -> advise(task.name))
			.filter(advice -> advice.verdict == verdict)
			.collect(Collectors.toList());
	}

	private List<String> goals(String task)
	{
		return data.goals.stream()
			// An item that only helps to train a skill is no reason to do a slow task.
			.filter(goal -> goal.source != null && goal.training == null && !Advisor.isDone(goal, state) && !state.hidden.contains("goal:" + goal.id))
			.filter(goal ->
			{
				final CoachData.Source source = data.sources.stream().filter(s -> s.id.equals(goal.source)).findFirst().orElseThrow(IllegalStateException::new);
				return source.tasks != null && source.tasks.stream().anyMatch(task::contains)
					&& (source.skills == null || source.skills.entrySet().stream().allMatch(e -> state.level(e.getKey()) >= e.getValue()))
					&& (source.quests == null || state.finishedQuests.containsAll(source.quests)) && !Advisor.tooSoon(goal, source, state);
			})
			.map(goal -> goal.name + data.sources.stream().filter(s -> s.id.equals(goal.source) && s.isLocked(state)).findFirst().map(s -> " (get the " + s.unlock.key.toLowerCase() + " first)").orElse(""))
			.limit(4)
			.collect(Collectors.toList());
	}
}
