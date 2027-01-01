/*
 * Copyright (c) 2018, Kruithne <kruithne@gmail.com>
 * Copyright (c) 2018, Psikoi <https://github.com/psikoi>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.skillcalculator;

import com.google.common.annotations.VisibleForTesting;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import net.runelite.api.Skill;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.skillcalculator.CalculatorType.SkillAction;
import net.runelite.client.plugins.skillcalculator.CalculatorType.SkillBonus;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;

/**
 * academy: RuneLite's calculator on this world's terms. Levels and XP are on the world's curve (Experience follows
 * config.json's xp_curve_divisor), and the XP multiplier starts at the rate this player's actions pay (the world sends
 * it in XP_RATE_VARP, in hundredths: their own multiplier times the world's), to two places; it can still be changed.
 * Where the skill pays plain 1x there is no multiplier to show, and its box is left out.
 * Every action listed is one the world has, so there is no F2P filter (530's academy worlds are all members) and no end goal
 * (OSRS's XP drop goals; the target starts a level up).
 */
class SkillCalculator extends JPanel
{
	static final int MAX_XP_MULTIPLIER = 1000;
	/** the server's platform.scaling.XpRate: the rate in hundredths, 0 before a world that sends it. */
	static final int XP_RATE_VARP = 3458;
	/** The first of the world's rates by skill, in the skills' order: a world can pay some skills more than the rest. */
	static final int SKILL_RATE_VARPS = 3920;
	/** 1x, in the hundredths the world sends. */
	static final int PLAIN_RATE = 100;

	private final UICalculatorInputArea uiInput;
	private final Client client;
	private final ItemManager itemManager;
	private final List<UIActionSlot> uiActionSlots = new ArrayList<>();
	private final UICombinedActionSlot combinedActionSlot;
	private final ArrayList<UIActionSlot> combinedActionSlots = new ArrayList<>();
	private final Map<SkillBonus, JCheckBox> bonusCheckBoxes = new HashMap<>();
	private final IconTextField searchBar = new IconTextField();

	private CalculatorType currentCalculator;
	private int currentLevel = 1;
	private int currentXP = Experience.getXpForLevel(currentLevel);
	private int targetLevel = currentLevel + 1;
	private int targetXP = Experience.getXpForLevel(targetLevel);
	private double xpMultiplier = 1;
	private int worldRate;
	private final Set<SkillBonus> currentBonuses = new HashSet<>();

	@Inject
	SkillCalculator(Client client, UICalculatorInputArea uiInput, ItemManager itemManager)
	{
		this.client = client;
		this.uiInput = uiInput;
		this.itemManager = itemManager;

		combinedActionSlot = new UICombinedActionSlot();

		searchBar.setIcon(IconTextField.Icon.SEARCH);
		searchBar.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 20, 30));
		searchBar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		searchBar.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		searchBar.addClearListener(this::onSearch);
		searchBar.addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyTyped(KeyEvent e)
			{
				onSearch();
			}
		});

		setLayout(new DynamicGridLayout(0, 1, 0, 5));

		// Register listeners on the input fields and then move on to the next related text field
		uiInput.getUiFieldCurrentLevel().addActionListener(e ->
		{
			onFieldCurrentLevelUpdated();
			uiInput.getUiFieldTargetLevel().requestFocusInWindow();
		});

		uiInput.getUiFieldCurrentXP().addActionListener(e ->
		{
			onFieldCurrentXPUpdated();
			uiInput.getUiFieldTargetXP().requestFocusInWindow();
		});

		uiInput.getUiFieldTargetLevel().addActionListener(e -> onFieldTargetLevelUpdated());
		uiInput.getUiFieldTargetXP().addActionListener(e -> onFieldTargetXPUpdated());
		uiInput.getUiFieldXPMultiplier().addChangeListener(e -> onFieldXPMultiplierUpdated());

		// academy: a target level counts as it is typed, without Enter
		uiInput.getUiFieldTargetLevel().addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyReleased(KeyEvent e)
			{
				onTargetLevelTyped();
			}
		});

		// Register focus listeners to calculate xp when exiting a text field
		uiInput.getUiFieldCurrentLevel().addFocusListener(buildFocusAdapter(e -> onFieldCurrentLevelUpdated()));
		uiInput.getUiFieldCurrentXP().addFocusListener(buildFocusAdapter(e -> onFieldCurrentXPUpdated()));
		uiInput.getUiFieldTargetLevel().addFocusListener(buildFocusAdapter(e -> onFieldTargetLevelUpdated()));
		uiInput.getUiFieldTargetXP().addFocusListener(buildFocusAdapter(e -> onFieldTargetXPUpdated()));
		uiInput.getUiFieldXPMultiplier().addFocusListener(buildFocusAdapter(e -> onFieldXPMultiplierUpdated()));
	}

	/** The rate the world pays [skill]'s actions at, in hundredths; 0 before it has sent one. */
	static int worldRate(Client client, Skill skill)
	{
		int own = client.getVarpValue(SKILL_RATE_VARPS + skill.ordinal());
		return own > 0 ? own : client.getVarpValue(XP_RATE_VARP);
	}

	/** Takes the world's rate for [skill] whenever it is new to the calculator (a rate typed in stays until the world's changes). */
	void showRate(Skill skill)
	{
		int rate = worldRate(client, skill);
		if (rate > 0 && rate != worldRate)
		{
			worldRate = rate;
			xpMultiplier = rate / 100.0;
		}
		uiInput.showXPMultiplier(worldRate > 0 && worldRate != PLAIN_RATE);
	}

	@VisibleForTesting
	double xpMultiplier()
	{
		return xpMultiplier;
	}

	void openCalculator(CalculatorType calculatorType, boolean forceReload)
	{
		// Update internal skill/XP values.
		currentXP = client.getSkillExperience(calculatorType.getSkill());
		currentLevel = Experience.getLevelForXp(currentXP);

		showRate(calculatorType.getSkill());

		if (forceReload || currentCalculator != calculatorType)
		{
			currentCalculator = calculatorType;
			currentBonuses.clear();

			targetLevel = enforceSkillBounds(currentLevel + 1);
			targetXP = Experience.getXpForLevel(targetLevel);

			// Remove all components (action slots) from this panel.
			removeAll();

			// Clear the search bar
			searchBar.setText(null);

			// Clear the combined action slots
			clearCombinedSlots();

			renderBonusOptions();

			// Add the combined action slot.
			add(combinedActionSlot);

			// Add the search bar
			add(searchBar);

			// Create action slots for the skill actions.
			renderActionSlots();
		}

		// Update the input fields.
		updateInputFields();
	}

	private void updateCombinedAction()
	{
		int size = combinedActionSlots.size();
		if (size > 1)
		{
			combinedActionSlot.setTitle(size + " actions selected");
		}
		else if (size == 1)
		{
			combinedActionSlot.setTitle("1 action selected");
		}
		else
		{
			combinedActionSlot.setTitle("No action selected");
			combinedActionSlot.setText("Shift-click to select multiple");
			return;
		}

		int xp = 0;

		for (UIActionSlot slot : combinedActionSlots)
		{
			xp += slot.getValue();
		}

		int actionCount = actionsNeeded(currentXP, targetXP, xp);

		combinedActionSlot.setText(formatXPActionString(xp, actionCount, "exp - "));
	}

	private void clearCombinedSlots()
	{
		for (UIActionSlot slot : combinedActionSlots)
		{
			slot.setSelected(false);
		}

		combinedActionSlots.clear();
	}

	private void renderBonusOptions()
	{
		final List<SkillBonus> skillBonuses = currentCalculator.getSkillBonuses();

		for (SkillBonus bonus : skillBonuses)
		{
			JPanel checkboxPanel = buildCheckboxPanel(bonus);

			add(checkboxPanel);
		}

		if (!skillBonuses.isEmpty())
		{
			add(Box.createRigidArea(new Dimension(0, 4)));
		}
	}

	private JPanel buildCheckboxPanel(SkillBonus bonus)
	{
		JPanel uiOption = new JPanel(new BorderLayout());
		JLabel uiLabel = new JLabel(generateDisplayNameForBonus(bonus));
		JCheckBox uiCheckbox = new JCheckBox();

		uiLabel.setForeground(Color.WHITE);
		uiLabel.setFont(FontManager.getRunescapeSmallFont());

		uiOption.setBorder(BorderFactory.createEmptyBorder(1, 7, 1, 0));

		// Adjust XP bonus depending on check-state of the boxes.
		uiCheckbox.addActionListener(event -> adjustCheckboxes(uiCheckbox, bonus));

		uiOption.add(uiLabel, BorderLayout.WEST);
		uiOption.add(uiCheckbox, BorderLayout.EAST);
		bonusCheckBoxes.put(bonus, uiCheckbox);

		return uiOption;
	}

	private static String generateDisplayNameForBonus(SkillBonus bonus)
	{
		return bonus.getName() + " (" + formatBonusPercentage(bonus.getValue()) + "%)";
	}

	@VisibleForTesting
	static String formatBonusPercentage(float bonus)
	{
		final int bonusValue = Math.round(10_000 * bonus);
		final float bonusPercent = bonusValue / 100f;
		final int bonusPercentInt = (int) bonusPercent;

		if (bonusPercent == bonusPercentInt)
		{
			return String.valueOf(bonusPercentInt);
		}
		else
		{
			return String.valueOf(bonusPercent);
		}
	}

	private void adjustCheckboxes(JCheckBox target, SkillBonus bonus)
	{
		// Check if target is stackable with any other bonuses
		for (Map.Entry<SkillBonus, JCheckBox> entry : bonusCheckBoxes.entrySet())
		{
			if (entry.getValue() != target && !entry.getKey().canBeStackedWith(bonus))
			{
				currentBonuses.remove(entry.getKey());
				entry.getValue().setSelected(false);
			}
		}

		if (target.isSelected())
		{
			currentBonuses.add(bonus);
		}
		else
		{
			currentBonuses.remove(bonus);
		}
		calculate();
	}

	private void renderActionSlots()
	{
		// Wipe the list of references to the slot components.
		uiActionSlots.clear();

		// Create new components for the action slots.
		for (SkillAction action : currentCalculator.getSkillActions())
		{
			JLabel uiIcon = new JLabel();

			itemManager.getImage(action.getIcon(), 1, false).addTo(uiIcon);

			UIActionSlot slot = new UIActionSlot(action, uiIcon);
			uiActionSlots.add(slot); // Keep our own reference.

			slot.addMouseListener(new MouseAdapter()
			{
				@Override
				public void mousePressed(MouseEvent e)
				{
					if (!e.isShiftDown())
					{
						clearCombinedSlots();
					}

					if (slot.isSelected())
					{
						combinedActionSlots.remove(slot);
					}
					else
					{
						combinedActionSlots.add(slot);
					}

					slot.setSelected(!slot.isSelected());
					updateCombinedAction();
				}
			});
		}

		uiActionSlots.forEach(this::add);
		revalidate();
		repaint();
	}

	private void calculate()
	{
		for (UIActionSlot slot : uiActionSlots)
		{
			SkillAction action = slot.getAction();
			float bonus = 1f;
			for (SkillBonus skillBonus : currentBonuses)
			{
				bonus *= skillBonus.getValue(); // academy: the server's bonuses are per skill, so every action takes them
			}
			final int xp = actionXpTenths(action.getXp(), bonus, xpMultiplier);
			final int actionCount = actionsNeeded(currentXP, targetXP, xp);

			slot.setText("Lvl. " + action.getLevel() + " (" + formatXPActionString(xp, actionCount, "exp) - "));
			slot.setAvailable(currentLevel >= action.getLevel());
			slot.setOverlapping(action.getLevel() < targetLevel);
			slot.setValue(xp);
		}

		updateCombinedAction();
	}

	/** An action's XP in tenths, as RuneLite counts it: its base XP times the bonuses and the XP rate, rounded down. */
	@VisibleForTesting
	static int actionXpTenths(float xp, float bonus, double xpMultiplier)
	{
		return (int) Math.floor(xp * 10f * bonus * xpMultiplier);
	}

	/** Actions of xpTenths each (summed, for the combined slot) to go from currentXP to targetXP; 0 when there. */
	@VisibleForTesting
	static int actionsNeeded(int currentXP, int targetXP, int xpTenths)
	{
		long neededXP = (long) (targetXP - currentXP) * 10;
		if (neededXP <= 0 || xpTenths <= 0)
		{
			return 0;
		}
		return (int) ((neededXP - 1) / xpTenths + 1);
	}

	private static String formatXPActionString(int xp, int actionCount, String expExpression)
	{
		int integer = xp / 10;
		int frac = xp % 10;
		return (frac != 0 ? (integer + "." + frac) : integer) + expExpression + NumberFormat.getIntegerInstance().format(actionCount) + (actionCount == 1 ? " action" : " actions");
	}

	private void updateInputFields()
	{
		if (targetXP < currentXP)
		{
			targetLevel = enforceSkillBounds(currentLevel + 1);
			targetXP = Experience.getXpForLevel(targetLevel);
		}

		final String cXP = String.format("%,d", currentXP);
		uiInput.setCurrentLevelInput(currentLevel);
		uiInput.setCurrentXPInput(cXP);
		uiInput.setTargetLevelInput(targetLevel);
		showTargetXP();
		uiInput.setXPMultiplier(Math.round(xpMultiplier * 100) / 100.0);
		calculate();
	}

	private void showTargetXP()
	{
		uiInput.setTargetXPInput(String.format("%,d", targetXP));
		uiInput.setNeededXP(String.format("%,d", targetXP - currentXP) + " XP required to reach target XP");
	}

	private void onFieldCurrentLevelUpdated()
	{
		int level = enforceSkillBounds(uiInput.getCurrentLevelInput());
		if (level != currentLevel) // academy: only passing through the box keeps the XP past the level
		{
			currentLevel = level;
			currentXP = Experience.getXpForLevel(level);
		}
		updateInputFields();
	}

	private void onFieldXPMultiplierUpdated()
	{
		xpMultiplier = enforceMultiplierBounds(uiInput.getXPMultiplierInput());
		updateInputFields();
	}

	private void onFieldCurrentXPUpdated()
	{
		currentXP = enforceXPBounds(uiInput.getCurrentXPInput());
		currentLevel = Experience.getLevelForXp(currentXP);
		updateInputFields();
	}

	private void onFieldTargetLevelUpdated()
	{
		int level = enforceSkillBounds(uiInput.getTargetLevelInput());
		if (level != targetLevel)
		{
			targetLevel = level;
			targetXP = Experience.getXpForLevel(level);
		}
		updateInputFields();
	}

	/** The target as far as it is typed; its own box is left to the typing, and a level already reached waits for the rest. */
	private void onTargetLevelTyped()
	{
		int level = enforceSkillBounds(uiInput.getTargetLevelInput());
		if (level == targetLevel || Experience.getXpForLevel(level) <= currentXP)
		{
			return;
		}
		targetLevel = level;
		targetXP = Experience.getXpForLevel(level);
		showTargetXP();
		calculate();
	}

	private void onFieldTargetXPUpdated()
	{
		targetXP = enforceXPBounds(uiInput.getTargetXPInput());
		targetLevel = Experience.getLevelForXp(targetXP);
		updateInputFields();
	}

	private static int enforceSkillBounds(int input)
	{
		return Math.min(Experience.MAX_VIRT_LEVEL, Math.max(1, input));
	}

	private static int enforceXPBounds(int input)
	{
		return Math.min(Experience.MAX_SKILL_XP, Math.max(0, input));
	}

	private static double enforceMultiplierBounds(double input)
	{
		return Math.min(MAX_XP_MULTIPLIER, Math.max(0.01, input));
	}

	private void onSearch()
	{
		//only show slots that match our search text
		uiActionSlots.forEach(slot ->
		{
			if (slotContainsText(slot, searchBar.getText()))
			{
				super.add(slot);
			}
			else
			{
				super.remove(slot);
			}

			revalidate();
		});
	}

	private static boolean slotContainsText(UIActionSlot slot, String text)
	{
		return slot.getActionName().toLowerCase().contains(text.toLowerCase());
	}

	private static FocusAdapter buildFocusAdapter(Consumer<FocusEvent> focusLostConsumer)
	{
		return new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				focusLostConsumer.accept(e);
			}
		};
	}
}
