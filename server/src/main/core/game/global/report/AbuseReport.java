package core.game.global.report;

import core.game.node.entity.player.Player;
import platform.integrations.discord.Discord;

/**
 * Represents an abuse report to file.
 * @author 'Vexia
 */
public final class AbuseReport {

	/**
	 * The name of the reporter.
	 */
	private final String reporter;

	/**
	 * The victim.
	 */
	private final String victim;

	/**
	 * The rule.
	 */
	private final Rule rule;

	/**
	 * The messages.
	 */
	private String messages;

	/**
	 * Constructs a new {@code AbuseReport {@code Object}.
	 * @param reporter the reporter.
	 * @param victim the victim.
	 * @param rule the rule broken.
	 */
	public AbuseReport(String reporter, String victim, Rule rule) {
		this.reporter = reporter;
		this.victim = victim;
		this.rule = rule;
	}

	/**
	 * Constructs the report and dispatches it to the database.
	 * @param player the player.
	 */
	public void construct(Player player, boolean mute) {
		// academy: one report a minute, one an hour about the same player; the mute tick counts only from staff, whatever the client sent (platform.live.Moderation)
		String ruleName = rule == null ? "UNKNOWN" : rule.name();
		String wait = platform.live.Moderation.reportWait(reporter, victim);
		if (wait != null) {
			player.getPacketDispatch().sendMessage(wait);
			return;
		}
		mute = mute && platform.live.Moderation.reportMute(player, victim, ruleName);
		platform.live.Reports.add(reporter, victim, ruleName, mute); // academy: a report always lands in the world's reports file, with what the reported player last said, for the staff (::reports) and the owners' staff route; the webhook is an extra
		platform.live.Moderation.staffNotice("[Report] " + reporter + " reported " + victim + ": " + ruleName + ". ::reports");
		player.getPacketDispatch().sendMessage("Thank-you, your abuse report has been received.");
		Discord.postPlayerAlert(victim, "Abuse Report - " + (rule == null ? "UNKNOWN" : rule.name())); // academy: a rule id the enum lacks is still a report
	}

	/**
	 * Gets the reporter.
	 * @return The reporter.
	 */
	public String getReporter() {
		return reporter;
	}

	/**
	 * Gets the victim.
	 * @return The victim.
	 */
	public String getVictim() {
		return victim;
	}

	/**
	 * Gets the rule.
	 * @return The rule.
	 */
	public Rule getRule() {
		return rule;
	}

	/**
	 * Gets the messages.
	 * @return The messages.
	 */
	public String getMessages() {
		return messages;
	}

	/**
	 * Sets the messages.
	 * @param messages The messages to set.
	 */
	public void setMessages(String messages) {
		this.messages = messages;
	}

}
