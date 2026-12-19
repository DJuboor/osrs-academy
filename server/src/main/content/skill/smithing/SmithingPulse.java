package content.skill.smithing;

import content.item.SmithingPlugin; // academy: hasHammer
import content.skill.skillcapes.SkillcapePerks;
import core.game.event.ResourceProducedEvent;
import core.cache.def.impl.ItemDefinition;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.diary.DiaryType;
import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.tools.StringUtils;

import static core.api.ContentAPIKt.hasRequirement;
import static core.api.ContentAPIKt.sendDialogue;
import content.data.Quests;

/**
 * Represents the pulse used to smith a bar.
 *
 * @author 'Vexia
 */
public class SmithingPulse extends SkillPulse<Item> {

    /**
     * Represents the animation to use.
     */
    private static final Animation ANIMATION = new Animation(898);

    /**
     * Represents the bar being made.
     */
    private final Bars bar;

    /**
     * Represents the amount to make.
     */
    private int amount;

    /**
     * Constructs a new {@code SmithingPulse} {@code Object}.
     *
     * @param player the player.
     * @param item   the item.
     */
    public SmithingPulse(Player player, Item item, Bars bar, int amount) {
        super(player, item);
        this.bar = bar;
        this.amount = amount;
    }

    @Override
    public boolean checkRequirements() {
        platform.scaling.Batching.ready(player, new Item(bar.getBarType().getBarType(), bar.getSmithingType().getRequired())); // academy: a set from noted bars
        if (platform.scaling.Batching.held(player, bar.getBarType().getBarType()) < bar.getSmithingType().getRequired() * amount) { // academy: noted bars count
            amount = platform.scaling.Batching.held(player, bar.getBarType().getBarType());
        }
        player.getInterfaceManager().close();
        if (content.area.tutisland.TutorialStage.smithingLocked(player, bar.getProduct())) { // academy: the island's anvil makes its dagger
            player.getDialogueInterpreter().sendDialogue("You only need to make a dagger here.");
            return false;
        }
        if (player.getSkills().getLevel(Skills.SMITHING) < bar.getLevel()) {
            player.getDialogueInterpreter().sendDialogue("You need a Smithing level of " + bar.getLevel() + " to make a " + ItemDefinition.forId(bar.getProduct()).getName() + ".");
            return false;
        }
        if (!player.getInventory().contains(bar.getBarType().getBarType(), bar.getSmithingType().getRequired())) {
            player.getDialogueInterpreter().sendDialogue("You don't have enough " + ItemDefinition.forId(bar.getBarType().getBarType()).getName().toLowerCase() + "s to make a " + bar.getSmithingType().name().replace("TYPE_", "").replace("_", " ").toLowerCase() + ".");
            return false;
        }
        if (!SmithingPlugin.hasHammer(player) && !SkillcapePerks.isActive(SkillcapePerks.BAREFISTED_SMITHING,player)) {
            player.getDialogueInterpreter().sendDialogue("You need a hammer to work the metal with.");
            return false;
        }
        if (!player.getQuestRepository().isComplete(Quests.THE_TOURIST_TRAP) && bar.getSmithingType() == SmithingType.TYPE_DART_TIP) {
            player.getDialogueInterpreter().sendDialogue("You need to complete Tourist Trap to smith dart tips.");
            return false;
        }
        if (bar.getSmithingType() == SmithingType.TYPE_PICKAXE && !player.getQuestRepository().isComplete(Quests.PERILS_OF_ICE_MOUNTAIN)) { // academy: 2009's pickaxe smithing needs Perils of Ice Mountain
            sendDialogue(player, "You need to complete Perils of Ice Mountain to smith pickaxes.");
            return false;
        }
        if (!hasRequirement(player, Quests.DEATH_PLATEAU, false) && bar.getSmithingType() == SmithingType.TYPE_CLAWS) {
            sendDialogue(player, "You need to complete Death Plateau to smith claws.");
            return false;
        }
        return true;
    }

    @Override
    public void animate() {
        if(SkillcapePerks.isActive(SkillcapePerks.BAREFISTED_SMITHING,player)){
            player.animate(new Animation(2068)); //Torag's Hammer animation lol
            return;
        }
        player.animate(ANIMATION);
    }

    private boolean begun;

    @Override
    public boolean reward() {
        // academy: the first pass only sets the action's pace, known by a flag: by a delay of 1, which smithing_ticks 1
        // (Express) makes every pass, the hammer would swing and nothing be made
        if (!begun) {
            begun = true;
            setDelay(platform.scaling.Scaling.smithingTicks(4)); // academy: smithing_ticks (Express)
            return false;
        }
        player.getInventory().remove(new Item(bar.getBarType().getBarType(), content.minigame.dungeoneering.RewardScrolls.barsUsed(player, bar.getBarType().getBarType(), bar.getSmithingType().getRequired()))); // academy: the scroll of efficiency
        final Item item = new Item(node.getId(), bar.getSmithingType().getProductAmount());
        player.getInventory().add(item);
        int sets = platform.scaling.Batching.process(player, java.util.Collections.singletonList(new Item(bar.getBarType().getBarType(), bar.getSmithingType().getRequired())), item.getId(), item.getAmount()); // academy: a batch an action from a batch of bars, each set its XP (Batching.xp)
        int saved = 0;
        for (int i = 0; i < sets; i++) saved += bar.getSmithingType().getRequired() - content.minigame.dungeoneering.RewardScrolls.barsUsed(player, bar.getBarType().getBarType(), bar.getSmithingType().getRequired()); // academy: the scroll of efficiency, each set
        platform.scaling.Batching.give(player, bar.getBarType().getBarType(), saved);
        player.dispatch(new ResourceProducedEvent(item.getId(), 1, player, bar.getBarType().getBarType()));
        player.getSkills().addExperience(Skills.SMITHING, bar.getBarType().getExperience() * bar.getSmithingType().getRequired(), true);
        content.skill.SkillingTasks.gathered(player, content.skill.Kind.SMITH, bar.getBarType().getBarType(), 1); // academy: the Skilling master's task, an item smithed
        String message = StringUtils.isPlusN(ItemDefinition.forId(bar.getProduct()).getName().toLowerCase()) ? "an" : "a";
        player.getPacketDispatch().sendMessage("You hammer the " + bar.getBarType().getBarName().toLowerCase().replace("smithing", "") + "and make " + message + " " + ItemDefinition.forId(bar.getProduct()).getName().toLowerCase() + ".");

        if (bar == Bars.BLURITE_CROSSBOW_LIMBS
                && player.getLocation().withinDistance(new Location(3000, 3145, 0), 10)) { // near Thurgo's anvil
            player.getAchievementDiaryManager().finishTask(player, DiaryType.FALADOR, 1, 9);
        }

        // Smith a steel longsword on the anvil in the jailhouse<br><br>sewers
        if (bar == Bars.STEEL_LONGSWORD && player.getLocation().withinDistance(Location.create(3112, 9688, 0))) {
            player.getAchievementDiaryManager().finishTask(player, DiaryType.LUMBRIDGE, 2, 0);
        }

        // Smith an adamantite medium helm on the south-east anvil in<br><br>Varrock, next to Aubury's Rune Shop
        if (bar == Bars.ADAMANT_MEDIUM_HELM && player.getLocation().withinDistance(Location.create(3247, 3404, 0))) {
            player.getAchievementDiaryManager().finishTask(player, DiaryType.VARROCK, 2, 3);
        }

        setDelay(platform.scaling.Scaling.smithingTicks(content.diary.DiaryPerks.smithingFaster(player) ? 3 : 4)); // academy: Varrock armour 2 and 3 smith slightly faster at times (2009); smithing_ticks (Express)
        amount--;
        return amount < 1;
    }

    @Override
    public void message(int type) {

    }

}
