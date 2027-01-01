package core.game.node.entity.player.info.login;

import core.api.Container;
import core.api.EquipmentSlot;
import core.game.component.Component;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.emote.Emotes;
import core.game.node.item.Item;
import core.game.world.map.RegionManager;
import core.net.packet.PacketRepository;
import core.net.packet.context.InterfaceContext;
import core.net.packet.out.Interface;
import core.plugin.Plugin;
import core.ServerConstants;
import core.game.interaction.InteractionListeners;
import core.game.node.entity.combat.equipment.WeaponInterface;
import content.interfaces.RulesAndInfo;
import core.tools.Log;
import core.game.world.GameWorld;
import core.game.world.repository.Repository;
import core.game.world.update.UpdateSequence;
import core.game.node.entity.player.link.SpellBookManager;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static core.api.ContentAPIKt.*;
import static core.tools.GlobalsKt.colorize;
import content.data.Quests;


/**
 * Sends the login configuration packets.
 *
 * @author Emperor
 */
public final class LoginConfiguration {

    /**
     * The login plugins.
     */
    private static final List<Plugin<Object>> LOGIN_PLUGINS = new ArrayList<>(20);

    /**
     * The lobby pane component.
     */
    private static final Component LOBBY_PANE = new Component(549);

    /**
     * The lobby interface component.
     */
    private static final Component LOBBY_INTERFACE = new Component(378);

    /**
     * The lobby message of the week models & constant to be set for auto selecting the models
     */
    private static final int[] MESSAGE_MODEL = {15, 16, 17, 18, 19, 20, 21, 22, 23, 405, 447, 622, 623, 679, 715, 800};
    private static int messModel;

    /**
     * Constructs a new {@Code LoginConfiguration} {@Code Object}
     */
    public LoginConfiguration() {
        /*
         * empty.
         */
    }

    /**
     * Configures the lobby login.
     *
     * @param player The player.
     */
    public static void configureLobby(Player player) {
        player.updateSceneGraph(true);
        // academy: never the lobby's welcome screen (378, "Click here to play"): every login goes straight into the world
        configureGameWorld(player);
    }

    /**
     * Configures the game world.
     *
     * @param player The player.
     */
    public static void configureGameWorld(final Player player) {
        sendGameConfiguration(player);
        Repository.getLobbyPlayers().remove(player);
        player.setPlaying(true);
        UpdateSequence.getRenderablePlayers().add(player);
        RegionManager.move(player, null, player.getLocation());
        player.getMusicPlayer().init();
        player.updateAppearance();
        player.getPlayerFlags().setUpdateSceneGraph(true);
        player.getPacketDispatch().sendInterfaceConfig(226, 1, true);

        if (player.getGlobalData().getTestStage() == 3 && !player.getEmoteManager().isUnlocked(Emotes.SAFETY_FIRST)) {
            // TODO: port this to save version later. when you do, please also do this for the Explore emote, which has a similar problem (e.g. player_name.json has this).
            player.getEmoteManager().unlock(Emotes.SAFETY_FIRST);
        }

        content.event.random.RandomEventInstance.recapture(player); // academy: a mandatory instanced random event takes the player back in
        int savedAttackStyle = player.getSettings().getAttackStyleIndex();
        for (Item item : player.getEquipment().toArray()) {
            //Run equip hooks for all items equipped on login.
            //We should have already been doing this.
            //Frankly, I don't even want to imagine the number of bugs us *not* doing this has caused.
            if (item == null) continue;
            if (removeItem(player, item, Container.EQUIPMENT)) {
                if (!InteractionListeners.run(item.getId(), player, item, true) || !player.getEquipment().add(item, true, false)) {
                    player.sendMessage(colorize("%RAs you can no longer wear " + item.getName() + ", it has been unequipped."));
                    addItemOrBank(player, item.getId(), item.getAmount());
                    if (equipSlot(item.getId()) == EquipmentSlot.WEAPON) {
                        // Default to accurate style if weapon frisk failed
                        WeaponInterface inter = player.getExtension(WeaponInterface.class);
                        inter.restoreAttackStyle(0);
                    }
                } else if (equipSlot(item.getId()) == EquipmentSlot.WEAPON) {
                    WeaponInterface inter = player.getExtension(WeaponInterface.class);
                    // Put player's weapon style back to how it was before it was re-equipped
                    if (!inter.restoreAutocast()) {
                        inter.restoreAttackStyle(savedAttackStyle);
                        inter.rememberStyle(); // academy: the style they left with is this weapon's from here on
                    }
                }
            }
        }

        SpellBookManager.SpellBook currentSpellBook = SpellBookManager.SpellBook.forInterface(player.getSpellBookManager().getSpellBook());
        if (currentSpellBook == SpellBookManager.SpellBook.ANCIENT && !hasRequirement(player, Quests.DESERT_TREASURE)) {
            player.sendMessage(colorize("%RAs you can no longer use Ancient Magic, you have been set back to Modern."));
            player.getSpellBookManager().setSpellBook(SpellBookManager.SpellBook.MODERN);
        } else if (currentSpellBook == SpellBookManager.SpellBook.LUNAR && !hasRequirement(player, Quests.LUNAR_DIPLOMACY)) {
            player.sendMessage(colorize("%RAs you can no longer use Lunar Magic, you have been set back to Modern."));
            player.getSpellBookManager().setSpellBook(SpellBookManager.SpellBook.MODERN);
        }
        player.getSpellBookManager().update(player);

        // 1050 is checked client-side for making piety/chivalry disallowed sfx, likely due to the minigame requirement.
        // Set it here unconditionally until the minigame is implemented.
        if (content.quest.kingsransom.KnightWaves.prayersUnlocked(player, false)) { // academy: the Knight Waves are built
            setVarbit(player, 3909, 8, false);
        }
        if(ServerConstants.RULES_AND_INFO_ENABLED)
            RulesAndInfo.openFor(player);
        // academy: saved mid-death (a world's stop, or a session cleared while dying): the death finishes now, its drop and respawn
        if (player.getSkills().getLifepoints() < 1) core.game.node.entity.combat.DeathTask.startDeath(player, null);
    }

    /**
     * Sends the game configuration packets.
     *
     * @param player The player to send to.
     */
    public static void sendGameConfiguration(final Player player) {
        player.getInterfaceManager().openWindowsPane(new Component(player.getInterfaceManager().isResizable() ? 746 : 548));
        player.getInterfaceManager().openChatbox(137);
        player.getInterfaceManager().openDefaultTabs();
        welcome(player);
        config(player);
        for (Plugin<Object> plugin : LOGIN_PLUGINS) {
            try {
                plugin.newInstance(player);
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }
        player.getAppearance().sync();
    }

    /**
     * Method used to welcome the player.
     *
     * @param player the player. Fullscreen mode Object id:
     */
    public static final void welcome(final Player player) {
        if (player.isArtificial()) {
            return;
        }
        // academy: Global's own two lines are not said at a login (GlobalChannel.JOINING): this one says how to talk there
        boolean global = platform.live.GlobalChannel.isIt(platform.live.GlobalChannel.INSTANCE.atLogin(player));
        player.getPacketDispatch().sendMessage("Welcome to " + ServerConstants.SERVER_NAME + "." + (global ? " Start a line with / to talk in Global." : ""));
        if (player.getDetails().isMuted()) {
            player.getPacketDispatch().sendMessage("You are muted.");
            player.getPacketDispatch().sendMessage("To prevent further mutes please read the rules.");
        }
    }

    /**
     * Method used to configure all possible settings for the player.
     *
     * @param player the player.
     */
    public static final void config(final Player player) {
        if(!player.isArtificial())
            log(LoginConfiguration.class, Log.INFO, "configuring player " + player.getUsername());
        player.getInventory().refresh();
        if (!player.isArtificial()) player.getBank().send(); // academy: for the client's Bank Memory
        player.getEquipment().refresh();
        player.getSkills().refresh();
        player.getSkills().configure();
        player.getSettings().update();
        player.getInteraction().setDefault();
        player.getPacketDispatch().sendRunEnergy();
        player.getFamiliarManager().login();
        player.getInterfaceManager().openDefaultTabs();
        setInterfaceText(player, "Friends List - " + ServerConstants.SERVER_NAME + " " + GameWorld.getSettings().getWorldId(), 550, 3);
        setInterfaceText(player, "Ignore List - " + ServerConstants.SERVER_NAME + " " + GameWorld.getSettings().getWorldId(), 551, 3); // academy: the Ignore list's title names the world too, as OSRS's
        setInterfaceText(player, "When you have finished playing " + ServerConstants.SERVER_NAME + ", always use the button below to logout safely.", 182, 0);
        player.getQuestRepository().syncronizeTab(player);
        player.getInterfaceManager().close();
        player.getEmoteManager().refresh();
        player.getInterfaceManager().openInfoBars();
        if(!player.isArtificial())
            log(LoginConfiguration.class, Log.INFO, "finished configuring player " + player.getUsername());
    }

    /**
     * Gets the message child for the inter id.
     * @notice GameSettings.kt contains the list of what these are
     * @param interfaceId The interface id.
     * @return The child id.
     */
    public static int getMessageChild(int interfaceId) {
        if (interfaceId == 622) {
            return 8;
        } else if (interfaceId == 16) {
            return 6;
        } else if (interfaceId == 20 || interfaceId == 623) {
            return 5;
        } else if (interfaceId == 15 || interfaceId == 18 || interfaceId == 19 || interfaceId == 21 || interfaceId == 22 || interfaceId == 447 || interfaceId == 405) {
            return 4;
        } else if (interfaceId == 17 || interfaceId == 23 || interfaceId == 800) {
            return 3;
        } else if (interfaceId == 715) {
            return 2;
        } else if (interfaceId == 679) {
            return 1;
        }
        return 0;
    }

    /**
     * Gets the last login string for the lobby.
     *
     * @param player the player.
     * @return the last login.
     */
    public static String getLastLogin(Player player) {
        player.getPacketDispatch().sendLastLoginInfo();
        String string = "You last logged in @timeAgo from:";
        long time = player.getDetails().getLastLogin();
        Date lastLogin = new Date(time);
        Date current = new Date(platform.clock.GameClock.wallMillis()); // academy: game clock
        long diff = current.getTime() - lastLogin.getTime();
        int days = (int) TimeUnit.DAYS.convert(diff, TimeUnit.MILLISECONDS);
        if (days < 1) {
            string = string.replace("@timeAgo", "earlier today");
        } else if (days == 1) {
            string = string.replace("@timeAgo", "yesterday");
        } else {
            string = string.replace("@timeAgo", days + " days ago");
        }
        return string;
    }


    /**
     * Gets the loginPlugins.
     *
     * @return The loginPlugins.
     */
    public static List<Plugin<Object>> getLoginPlugins() {
        return LOGIN_PLUGINS;
    }

}
