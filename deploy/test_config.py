"""deploy/config.py: config.yaml's worlds rendered over upstream's server config."""

import fnmatch
import importlib.util
import json
import re
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("config", ROOT / "deploy/config.py")
config = importlib.util.module_from_spec(spec)
spec.loader.exec_module(config)


def conf(tmp_path, text: str) -> dict:
    """config.yaml with `text`, loaded."""
    (tmp_path / "config.yaml").write_text(text)
    config.CONFIG = tmp_path / "config.yaml"
    return config.load()


def keys(rendered: str) -> dict:
    return {l.split(" = ")[0]: l.split(" = ", 1)[1].split(" #")[0] for l in rendered.splitlines() if " = " in l}


def test_a_world_under_its_old_name_is_refused(tmp_path):
    # Given a config written before the worlds were renamed (live, scratch), When it is read, Then it is refused, naming the new
    with pytest.raises(SystemExit, match=r"live \(now express\), scratch \(now dev\)"):
        conf(tmp_path, "worlds:\n  live: {id: 6}\n  scratch: {id: 7}\n")


def test_a_world_starts_from_its_roles_defaults_and_config_wins(tmp_path):
    # Given a dev world that names its own preset
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n  dev: {id: 7, preset: express}\n")
    express, dev = keys(config.render(c, "express")), keys(config.render(c, "dev"))
    # Then each keeps every upstream key, its role's switches, and config's value where it set one
    assert express["preset"] == '"express"' and express["minigame_bots_cw"] == "32" and "fixtures" not in express
    assert express["action_buffer"] == "true" and "action_buffer" not in dev
    assert express["desert_armour_heat"] == "false" and "desert_armour_heat" not in dev
    assert dev["preset"] == '"express"' and dev["fixtures"] == "true" and dev["debug"] == "true"
    assert express["world_id"] == '"6"' and "database_password" in express


def test_a_world_logs_in_to_its_database_as_the_user_it_is_given_else_upstreams_root(tmp_path):
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    assert keys(config.render(c, "express", "pw", "game"))["database_username"] == '"game"'
    assert keys(config.render(c, "express", "pw"))["database_username"] == '"root"'   # research/rl/pool.sh's own database


def test_a_world_enforces_the_operator_token_unless_it_is_open(tmp_path):
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n  dev: {id: 7, open: true}\n")
    assert "agent_http_open" not in keys(config.render(c, "express"))
    assert keys(config.render(c, "dev"))["agent_http_open"] == "true"


def test_defaults_reach_every_world_and_a_lean_world_has_no_bots_unless_it_asks(tmp_path):
    c = conf(tmp_path, "defaults: {world_bots: 20}\nworlds:\n  express: {id: 6}\n  rl: {id: 101, lean: true, random_events: true}\n")
    express, rl = keys(config.render(c, "express")), keys(config.render(c, "rl"))
    assert express["world_bots"] == rl["world_bots"] == "20"
    assert rl["enable_bots"] == "false" and rl["minigame_bots"] == "false" and rl["random_events"] == "true"
    assert express.get("enable_bots", "true") == "true"


def test_worlds_of_one_group_share_the_homes_database_and_fixtures_never_join_the_live_worlds(tmp_path):
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n  clone: {id: 9, group: express}\n  dev: {id: 7}\n")
    assert config.home(c, "clone") == "express" and config.home(c, "dev") == "dev"
    assert keys(config.render(c, "clone"))["database_address"] == '"academy-express-db-1"'
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n  practice: {id: 9, group: express, fixtures: true}\n")
    with pytest.raises(SystemExit, match="fixtures"):
        config.render(c, "practice")


def test_only_beta_has_a_tester_that_never_dies(tmp_path):
    # Given every role, as config.yaml names them with nothing of their own
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n  dev: {id: 7}\n  normal: {id: 5}\n  quest: {id: 8}\n  beta: {id: 9}\n  other: {id: 10}\n")
    # Then Beta names its tester, and Express and every world that does not set it has none
    assert keys(config.render(c, "beta"))["tester"] == '"beta_tester"'
    assert all("tester" not in keys(config.render(c, w)) for w in ("express", "dev", "normal", "quest", "other"))
    # And a world that is not Beta is refused one, Express first
    for w in ("express", "normal", "other"):
        c = conf(tmp_path, f"worlds:\n  {w}: {{id: 6, tester: someone}}\n")
        with pytest.raises(SystemExit, match="tester"):
            config.render(c, w)


def test_a_groups_worlds_reach_each_others_agent_layers_and_a_world_alone_none(tmp_path):
    # Given Express with Normal on its accounts, and the dev world in a group of its own
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n  normal: {id: 5}\n  dev: {id: 7}\n")
    # Then each of the group names the other by its container on the home's network (an MCP call for a character there)
    assert keys(config.render(c, "express"))["world_agents"] == '["5|http://academy-normal-server-1:7795"]'
    assert keys(config.render(c, "normal"))["world_agents"] == '["6|http://academy-express-server-1:7796"]'
    assert "world_agents" not in keys(config.render(c, "dev"))


def test_a_groups_worlds_share_one_global_channel(tmp_path):
    # Given Express with Normal on its accounts, and the dev world in a group of its own
    c = conf(tmp_path, "worlds:\n  express: {id: 6, name: Academy}\n  normal: {id: 5}\n  dev: {id: 7}\n")
    # Then the group's default clan has one owner, the first world's name, and the dev world its own
    assert [keys(config.render(c, w))["default_clan"] for w in ("express", "normal")] == ['"Academy"'] * 2
    assert keys(config.render(c, "dev"))["default_clan"] != '"Academy"'


def test_a_worlds_account_limits_go_under_world_and_unset_leave_the_servers_defaults(tmp_path):
    # Given a self-hosted world that sets the three limits (platform.accounts.Characters) and one that sets none
    c = conf(tmp_path, "worlds:\n  express: {id: 6, characters_max: 80, characters_per_day: 30, ai_at_once: 0}\n  dev: {id: 7}\n")
    rendered = config.render(c, "express")
    world = rendered.split("[world]\n", 1)[1].split("\n[", 1)[0]
    # Then they are settings under [world], where the server reads them; unset, the server's own (50, 15, adaptive)
    assert {k: keys(world)[k] for k in ("characters_max", "characters_per_day", "ai_at_once")} == {"characters_max": "80", "characters_per_day": "30", "ai_at_once": "0"}
    assert not {"characters_max", "characters_per_day", "ai_at_once"} & keys(config.render(c, "dev")).keys()


def test_the_downloadable_client_is_lives_with_the_friends_keys_over_it(tmp_path):
    # Given a host with no friends: keys, Then the downloadable client's config is the express world's own, updating itself
    c = conf(tmp_path, "address: 192.0.2.11\nworlds:\n  dev: {id: 7}\n  express: {id: 6}\n")
    assert config.friends(c) == {**config.client(c, "express"), "update_check": True}
    assert config.get(c, "downloads_url") == "http://192.0.2.11:7796/api/client/download/"
    # When players reach the worlds at another address than this machine does
    c = conf(tmp_path, "address: 192.0.2.11\nworlds:\n  express: {id: 6}\n"
                       "friends: {ip_address: play.example, copilot_url: 'https://play.example:8443', invite_note: Ask first.}\n")
    # Then those keys win, the rest stays the world's, and the wiki's download links follow
    f = config.friends(c)
    assert (f["ip_address"], f["copilot_url"], f["invite_note"], f["js5_port"]) == ("play.example", "https://play.example:8443", "Ask first.", 43600)
    assert config.services_env(c)["DOWNLOADS_URL"] == "https://play.example:8443/api/client/download/"


def test_a_world_and_the_internal_services_publish_where_their_own_bind_says(tmp_path):
    # Given a public host whose dev world, agent layers, viewer and seat server stay private
    c = conf(tmp_path, "bind: 0.0.0.0\nagent_bind: 127.0.0.1\nviewer: {bind: 127.0.0.1}\nseats: {serve: true, bind: 10.0.0.2}\n"
                       "worlds:\n  express: {id: 6}\n  dev: {id: 7, bind: 127.0.0.1}\n  open: {id: 4, preset: express, agent_bind: 0.0.0.0}\n")
    # Then the game answers anyone on express and nobody outside on the dev world, and each agent layer where it is told
    assert (config.env(c, "express")["BIND"], config.env(c, "express")["AGENT_BIND"]) == ("0.0.0.0", "127.0.0.1")
    assert (config.env(c, "dev")["BIND"], config.env(c, "dev")["AGENT_BIND"]) == ("127.0.0.1", "127.0.0.1")
    assert config.env(c, "open")["AGENT_BIND"] == "0.0.0.0"
    e = config.services_env(c)
    assert (e["BIND"], e["VIEWER_BIND"], e["SEATS_BIND"]) == ("0.0.0.0", "127.0.0.1", "10.0.0.2")
    assert "\nbind = " not in config.render(c, "dev") and "agent_bind" not in config.render(c, "open")
    # And with none of them set, everything follows config's bind as before
    c = conf(tmp_path, "bind: 0.0.0.0\nworlds:\n  express: {id: 6}\n")
    assert config.env(c, "express")["AGENT_BIND"] == "0.0.0.0" and config.services_env(c)["VIEWER_BIND"] == "0.0.0.0"


def test_ports_and_the_client_follow_the_world_id(tmp_path):
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  dev: {id: 7}\n")
    e = config.env(c, "dev")
    assert (e["GAME_PORT"], e["AGENT_PORT"], e["TICK_MS"]) == (43601, 7797, 100)
    cl = config.client(c, "dev")
    # the hopper asks world n at server_port + n (rt4.AcademyHop.port): the base port and the world's own id
    assert (cl["server_port"], cl["world"], cl["js5_port"], cl["ip_address"]) == (43594, 7, 43601, "10.0.0.2")


def test_two_worlds_with_one_id_are_refused(tmp_path):
    with pytest.raises(SystemExit, match="same id"):
        conf(tmp_path, "worlds:\n  express: {id: 6}\n  other: {id: 6}\n")


def test_the_tests_run_on_the_worlds_host_unless_config_names_another(tmp_path):
    assert config.get(conf(tmp_path, "host: box\nworlds:\n  express: {id: 6}\n"), "test_host") == "box"
    assert config.get(conf(tmp_path, "host: box\ntest_host: box2\nworlds:\n  express: {id: 6}\n"), "test_host") == "box2"


def test_backups_are_copied_where_the_config_says_and_nowhere_by_default(tmp_path):
    assert config.get(conf(tmp_path, "worlds:\n  express: {id: 6}\n"), "backup_copy_to") == ""
    c = conf(tmp_path, "backup_copy_to: backup@10.0.0.2::rs\nworlds:\n  express: {id: 6}\n")
    assert config.get(c, "backup_copy_to") == "backup@10.0.0.2::rs"
    # and uploaded to a bucket when one is named, as s3://<bucket>/<prefix>
    assert config.get(conf(tmp_path, "worlds:\n  express: {id: 6}\n"), "backup_s3") == ""
    assert config.get(conf(tmp_path, "backup_s3: s3://rs-backups/backups/\nworlds:\n  express: {id: 6}\n"), "backup_s3") == "s3://rs-backups/backups"
    with pytest.raises(SystemExit, match="backup_s3"):
        conf(tmp_path, "backup_s3: rs-backups\nworlds:\n  express: {id: 6}\n")


def test_reports_s3_is_a_bucket_and_prefix(tmp_path):
    # Given a host with reports_s3, Then it is read without its trailing slash, and anything but s3://<bucket>/<prefix> is refused
    c = conf(tmp_path, "reports_s3: s3://rsb/reports/\nworlds:\n  express: {id: 6}\n")
    assert config.get(c, "reports_s3") == "s3://rsb/reports"
    with pytest.raises(SystemExit, match="reports_s3"):
        conf(tmp_path, "reports_s3: rsb\nworlds:\n  express: {id: 6}\n")


def test_the_hosts_check_is_told_its_worlds_services_names_and_channels(tmp_path):
    # Given a public host with a domain, two worlds, a bucket and alert channels
    c = conf(tmp_path, "host: rs\naddress: play.example.org\ndomain: example.org\nbackup_s3: s3://rsb/backups\n"
                       "alerts: {discord_webhook: 'https://discord.example/hook', sns_topic: 'arn:aws:sns:us-east-1:1:t', disk_warn: 70}\n"
                       "worlds:\n  express: {id: 6}\n  normal: {id: 5}\n")
    m = config.monitor(c, "rs")
    # Then the check knows each world's port and tick, every container and name to look at, its thresholds and channels
    assert [(w["name"], w["title"], w["port"], w["tick_ms"]) for w in m["worlds"]] == [("express", "Express", 7796, 400), ("normal", "Normal", 7795, 600)]
    assert m["containers"] == ["academy-express-server-1", "academy-express-db-1", "academy-normal-server-1", "academy-normal-db-1",
                               "academy-services-wiki-1", "academy-services-web-1", "academy-services-tls-1"]
    assert m["tls"] == ["example.org", "www.example.org", "wiki.example.org", "w6.play.example.org", "w5.play.example.org", "play.example.org"]
    assert m["http"] == {"wiki": 7810, "web": 7850} and m["backup_s3"] == "s3://rsb/backups" and m["thresholds"] == {"disk_warn": 70}
    assert m["brand"] == "OSRS Academy"  # the name its messages go by (web.name, else the Express world's); plain text unless asked
    assert m["alerts"] == {"discord_webhook": "https://discord.example/hook", "sns_topic": "arn:aws:sns:us-east-1:1:t"} and m["mail"] == {}
    # and the table `just status` asks for carries no channel
    assert "alerts" not in config.monitor(c, "rs", alerts=False) and "mail" not in config.monitor(c, "rs", alerts=False)
    # a machine that runs worlds only has no services or names to check
    c = conf(tmp_path, "host: a\naddress: 10.0.0.1\ndomain: example.org\nworlds:\n  express: {id: 6, host: b, address: 10.0.0.2}\n")
    assert config.monitor(c, "b")["http"] == {} and config.monitor(c, "b")["tls"] == [] and config.monitor(c, "b")["containers"] == ["academy-express-server-1", "academy-express-db-1"]


def test_the_residents_get_a_fight_server_only_when_config_names_one(tmp_path):
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\nagents: {residents: true}\n")
    assert "OSRS_FIGHT_URL" not in config.services_env(c)  # unset: the services' environment does not move
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\nagents: {residents: true, fight_url: 'http://rlfight:7830'}\n")
    assert config.services_env(c)["OSRS_FIGHT_URL"] == "http://rlfight:7830"


def test_the_websites_release_directory_is_the_configs_or_left_to_the_data_dir(tmp_path):
    assert "RESEARCH_DIR" not in config.services_env(conf(tmp_path, "worlds:\n  express: {id: 6}\n"))
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\nweb: {research_dir: /srv/research}\n")
    assert config.services_env(c)["RESEARCH_DIR"] == "/srv/research"


def test_the_seat_server_runs_and_reaches_the_worlds_only_when_config_turns_it_on(tmp_path):
    # Given no seats key: no profile, no environment, no world told of a server
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    env = config.services_env(c)
    assert "seats" not in env["COMPOSE_PROFILES"] and "SEATS_PORT" not in env
    assert "rl_seats_url" not in keys(config.render(c, "express"))
    # When it is on with two tiers' checkpoints, Then the profile runs them and every world knows its address, its
    # games' dials still off unless a world sets one
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n  dev: {id: 7, rl_bots_duel: true}\n"
                       "seats: {serve: true, mem_gb: 3, cpuset: 5-9, policies: {novice: /runs/a/u1.pt, elite: /runs/b/u9.pt}}\n")
    env = config.services_env(c)
    assert "seats" in env["COMPOSE_PROFILES"] and env["SEATS_PORT"] == 7840 and env["SEATS_MEM_GB"] == 3 and env["SEATS_CPUSET"] == "5-9"
    assert env["SEATS_POLICIES"] == "--policy novice=/runs/a/u1.pt --policy elite=/runs/b/u9.pt"
    express, dev = keys(config.render(c, "express")), keys(config.render(c, "dev"))
    assert express["rl_seats_url"] == '"http://10.0.0.2:7840"' and "rl_bots_duel" not in express
    assert dev["rl_bots_duel"] == "true"
    # and the dev world's play is kept for training, live's is not
    assert dev["rl_log_live"] == "true" and "rl_log_live" not in express


def test_the_questing_world_shares_lives_accounts_and_keeps_its_own_saves(tmp_path):
    # Given express and the Questing world with nothing but its id
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n  quest: {id: 9}\n")
    q = keys(config.render(c, "quest"))
    # Then it logs in against express's database, on Express, as a Questing world, with no fixtures
    assert config.home(c, "quest") == "express" and q["database_address"] == '"academy-express-db-1"'
    assert q["preset"] == '"express"' and q["questing"] == "true" and q["questing_rl"] == "true" and "fixtures" not in q
    e = config.env(c, "quest")
    assert (e["GAME_PORT"], e["AGENT_PORT"]) == (43603, 7799)
    # and its saves are its own: the compose file mounts its own data/players, never the home's
    mounts = [v.replace("${SAVES}", e["SAVES"]).replace("${HOME_SAVES}", e["HOME_SAVES"])
              for v in yaml.safe_load((ROOT / "deploy/docker/world.group.yml").read_text())["services"]["server"]["volumes"]]
    # with the home's saves read-only beside them, where Beta copies a character from at its first login
    assert mounts == ["./data/players:/app/server/data/players", "../express/data/players:/app/server/data/home-players:ro"]
    # while a world of the group that shares saves mounts the home's
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n  clone: {id: 10, group: express, preset: express}\n")
    assert config.env(c, "clone")["SAVES"] == "../express/data/players"


def test_own_saves_need_a_home_elsewhere(tmp_path):
    c = conf(tmp_path, "worlds:\n  alone: {id: 9, saves: own, preset: express}\n")
    with pytest.raises(SystemExit, match="saves"):
        config.env(c, "alone")


def test_the_world_list_tags_the_questing_world_and_takes_its_name_from_config(tmp_path):
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n  quest: {id: 9, list_name: Speedruns}\n")
    rows = config.world_list(c)
    assert '"9|Speedruns|10.0.0.2|Quest Speedruns|express|ownsaves,questing|3"' in rows
    assert '"6|Express|10.0.0.2|Express|express||2"' in rows


def test_the_world_list_names_each_world_by_what_it_is_for(tmp_path):
    # Given express (its server name set in config) and dev
    c = conf(tmp_path, "worlds:\n  express: {id: 6, name: rs09.main}\n  dev: {id: 7}\n")
    # Then the list carries each role's list name and activity, and the server keeps its own name
    rows = config.world_list(c)
    assert '"6|Express|127.0.0.1|Express|express||2"' in rows and '"7|Testing|127.0.0.1|Agent Testing|dev|unlisted|5"' in rows
    express = keys(config.render(c, "express"))
    assert express["name"] == '"rs09.main"' and "list_name" not in express


def test_beta_shares_lives_accounts_keeps_its_own_saves_and_tags_itself_recorded(tmp_path):
    # Given express and Beta (the `beta` role) with nothing but its id
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n  beta: {id: 8}\n")
    b = keys(config.render(c, "beta"))
    # Then it logs in against express's database on express's preset, takes manual tests, has no fixtures and its own saves
    assert config.home(c, "beta") == "express" and b["database_address"] == '"academy-express-db-1"'
    assert b["preset"] == '"express"' and b["manual_tests"] == "true" and "fixtures" not in b
    assert b["enable_bots"] == "true" and config.env(c, "beta")["SAVES"] == "./data/players"
    # and the world list names it Beta, says it records, and tags it
    assert '"8|Beta|10.0.0.2|Beta (recorded)|express|ownsaves,beta|4"' in config.world_list(c)


def test_the_normal_world_plays_2009s_rules_on_lives_accounts_with_its_own_saves(tmp_path):
    # Given express and the Normal world with nothing but its id
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n  normal: {id: 5}\n")
    n = keys(config.render(c, "normal"))
    # Then it logs in against express's database on the authentic preset (2009's rates, quests not done), with express's bots
    assert config.home(c, "normal") == "express" and n["database_address"] == '"academy-express-db-1"'
    assert n["preset"] == '"authentic"' and n["enable_bots"] == "true" and n["minigame_bots"] == "true" and "fixtures" not in n
    assert config.env(c, "normal")["SAVES"] == "./data/players" and config.env(c, "normal")["GAME_PORT"] == 43599
    # and the world list names it Normal
    assert '"5|Normal|10.0.0.2|Normal|express|ownsaves|1"' in config.world_list(c)


def test_the_hopper_reads_normal_express_quest_beta_by_world_number(tmp_path):
    # Given every world at its default id
    c = conf(tmp_path, "worlds:\n  express: {}\n  beta: {}\n  quest: {}\n  normal: {}\n")
    # Then sorted by world, as the hopper sorts them, the names read Normal, Express, Quest, Beta
    rows = sorted((int(r.split("|")[0].strip('"[ ')), r.split("|")[1]) for r in config.world_list(c).strip("[]").split(", "))
    assert [name for _, name in rows] == ["Normal", "Express", "Quest", "Beta"]


def test_players_see_worlds_numbered_from_one_while_ids_keep_the_ports(tmp_path):
    # Given every world at its default id, and one more world of no role
    c = conf(tmp_path, "worlds:\n  express: {}\n  beta: {}\n  quest: {}\n  normal: {}\n  dev: {}\n  trial: {id: 10}\n")
    # Then Normal is 1, Express 2, Quest 3, Beta 4, the dev world last and the other after it; the ports still follow the id
    assert {n: w["number"] for n, w in c["worlds"].items()} == {"normal": 1, "express": 2, "quest": 3, "beta": 4, "dev": 5, "trial": 6}
    assert config.env(c, "express")["GAME_PORT"] == 43600 and config.client(c, "express")["world_number"] == 2
    assert {w["name"]: w["number"] for w in config.web_config(c)["worlds"]}["Express"] == 2
    # and a number given twice is refused
    with pytest.raises(SystemExit, match="same number"):
        conf(tmp_path, "worlds:\n  express: {number: 1}\n  normal: {}\n")


def test_express_and_normal_offer_ironman_at_the_tutorials_end_and_the_others_do_not(tmp_path):
    # Given every world at its default
    c = conf(tmp_path, "worlds:\n  express: {}\n  normal: {}\n  beta: {}\n  quest: {}\n")
    # Then the magic tutor offers ironman mode on Express and Normal only (Hans in Lumbridge offers it everywhere)
    assert {w: keys(config.render(c, w)).get("ironman") for w in ("express", "normal", "beta", "quest")} == \
        {"express": "true", "normal": "true", "beta": "false", "quest": "false"}


def test_the_models_memory_is_set_from_config_and_defaults_to_the_bench(tmp_path):
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\nmodel: {selfhost: true}\n")
    e = config.services_env(c)
    assert (e["OSRS_LLM_GPU_MEMORY"], e["OSRS_LLM_KV_BYTES"], e["OSRS_LLM_MAX_LEN"]) == (0.37, 15569256448, 131072)
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\nmodel: {selfhost: true, gpu_memory: 0.25, kv_cache_bytes: 4.0e9, max_len: 32768}\n")
    e = config.services_env(c)
    assert (e["OSRS_LLM_GPU_MEMORY"], e["OSRS_LLM_KV_BYTES"], e["OSRS_LLM_MAX_LEN"]) == (0.25, 4000000000, 32768)


def test_a_worlds_fight_server_is_told_how_to_reach_the_world(tmp_path):
    # Given a world whose Group Finder's RL members fight through a fight server, and one with none
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n  dev: {id: 7, rl_fight_url: 'http://10.0.0.2:7831'}\n")
    express, dev = keys(config.render(c, "express")), keys(config.render(c, "dev"))
    # Then only that world has the server, with its own agent URL for the server to step its members through
    assert "rl_fight_url" not in express and "rl_fight_world" not in express
    assert dev["rl_fight_url"] == '"http://10.0.0.2:7831"' and dev["rl_fight_world"] == '"http://10.0.0.2:7797/mcp"'
    # And rl_members switches a world on with the fight server on its network, which reaches the world there by name
    # (its agent port may be on loopback only, as on the public host)
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6, rl_members: true}\n")
    express = keys(config.render(c, "express"))
    assert express["rl_fight_url"] == '"http://rlfight:7830"' and express["rl_fight_world"] == '"http://academy-express-server-1:7796/mcp"' and "rl_members" not in express


def test_a_host_without_the_rl_pool_serves_the_policy_from_the_image(tmp_path):
    # Given the public host's form: rl_image, seats on loopback, RL members on two worlds and a world on another machine
    c = conf(tmp_path, "address: play.example.org\nbind: 0.0.0.0\nrl_image: true\nrl_runs_from: 'box:~/ra/rl-runs'\n"
                       "seats: {serve: true, bind: 127.0.0.1, policies: {default: model}, games: {stealingcreation: model}}\n"
                       "worlds:\n  express: {id: 6, rl_members: true, rl_bots_duel: true}\n  normal: {id: 5, rl_members: true}\n"
                       "  dev: {id: 7, bind: 127.0.0.1}\n  trial: {id: 10, host: box2, address: 10.0.0.3, rl_members: true}\n")
    env = config.services_env(c)
    # Then the image's two servers run, not the pool's seats (which reserve a GPU), the fight server holding the host's
    # worlds with RL members by agent port, and the seat server published on loopback only
    profiles = env["COMPOSE_PROFILES"].split(",")
    assert "rl-seats" in profiles and "rl-fight" in profiles and "seats" not in profiles
    assert env["FIGHT_TOKENS"] == "--token 7796=/tmp/token --token 7795=/tmp/token" and env["SEATS_BIND"] == "127.0.0.1"
    assert "FIGHT_LOG" not in env  # none of its worlds keeps its play (rl_log_live)
    assert env["SEATS_POLICIES"] == "--policy default=model --game stealingcreation=model"
    # and the host's worlds ask both by name on their networks, the other machine's at the address
    express, trial = keys(config.render(c, "express")), keys(config.render(c, "trial"))
    assert express["rl_seats_url"] == '"http://rlseats:7840"' and express["rl_bots_duel"] == "true"
    assert express["rl_seats_games"] == '"stealingcreation"'  # the spaces a person's game may be handed over in: the server's
    assert express["rl_fight_url"] == '"http://rlfight:7830"' and express["rl_fight_world"] == '"http://academy-express-server-1:7796/mcp"'
    assert trial["rl_seats_url"] == '"http://play.example.org:7840"' and trial["rl_fight_url"] == '"http://play.example.org:7830"'
    # and the deploy copies the one model's checkpoint with its run's manifest (research/rl/league/fight.json's model)
    run, unit = config.json.loads((config.ROOT / "research/rl/league/fight.json").read_text())["model"].split("/")
    assert config.rl_files(c) == [f"{run}/manifest.json", f"{run}/checkpoints/{unit}.pt"]
    assert config.get(c, "rl_image") == "true" and config.get(c, "rl_runs_from") == "box:~/ra/rl-runs"
    # and those two services ask for no GPU, take a low CPU weight and at most 1 GB, the fight server publishing no port
    svc = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())["services"]
    for name, profile in (("rlseats", "rl-seats"), ("rlfight", "rl-fight")):
        s = svc[name]
        assert s["profiles"] == [profile] and s["container_name"] == name and s["image"] == "academy-rl" and "deploy" not in s
        assert s["cpu_shares"] <= 256 and s["mem_limit"] == "1g"
    assert svc["rlfight"]["ports"] == [] and "rs_rl.fight" in svc["rlfight"]["command"][-1]
    # the image runs as nobody, so a token it reads is nobody's (root's 0400 file crash-looped the fight server); a service
    # run as root (the Bench bots', whose bots run as nobody) keeps it root's, out of its bots' reach
    for s in (s for s in svc.values() if s.get("image") == "academy-rl"):
        assert all(t.get("uid", "0") == ("0" if s.get("user") == "0" else "65534") for t in s.get("secrets", [])), s["container_name"]
    # while a GPU host without rl_image runs the pool's seats, and the image's fight server for its own worlds (a dev world
    # plays the pinned commit's policy, as the public host's do), copying the fight server's checkpoints only
    c = conf(tmp_path, "address: 10.0.0.2\nseats: {serve: true, games: {stealingcreation: /runs/r21-sc-s1/pool/u650.pt}}\n"
                       "worlds:\n  express: {id: 6, rl_members: true}\n  trial: {id: 10, host: box2, address: 10.0.0.3, rl_members: true, preset: express}\n")
    env = config.services_env(c)
    profiles = env["COMPOSE_PROFILES"].split(",")
    assert {"seats", "rl-fight"} <= set(profiles) and "fight" not in profiles and "rl-seats" not in profiles
    assert env["FIGHT_TOKENS"] == "--token 7796=/tmp/token"
    # and a dev world among them has its fights kept for training, in the live folder the fight server may write
    c2 = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  dev: {id: 7, rl_members: true}\n")
    assert config.services_env(c2)["FIGHT_LOG"] == "--log-dir /live" and "${FIGHT_LOG:-}" in svc["rlfight"]["command"][-1]
    assert "${DATA_DIR}/rl-runs/live:/live" in svc["rlfight"]["volumes"]
    assert config.rl_files(c) == [f"{run}/manifest.json", f"{run}/checkpoints/{unit}.pt"] and config.get(c, "rl_image") == ""
    assert "fight" not in svc
    # and `stack.sh up services` keeps exactly the profiles' containers running: the pool's seat server under compose's
    # name and the image's fight server under its own, not the image's seat server
    running = config.services_containers(c)
    assert {"academy-services-seats-1", "rlfight"} <= set(running) and "rlseats" not in running
    # and no world asking: no fight server, nothing copied
    c = conf(tmp_path, "seats: {serve: true}\nworlds:\n  express: {id: 6}\n")
    assert "rl-fight" not in config.services_env(c)["COMPOSE_PROFILES"].split(",") and "FIGHT_TOKENS" not in config.services_env(c)
    assert config.rl_files(c) == []


def test_every_world_runs_on_the_one_host_unless_it_names_its_own(tmp_path):
    # Given no world naming a host: every world and the services on config's host, at its address
    c = conf(tmp_path, "host: box\naddress: 10.0.0.2\nworlds:\n  express: {id: 6}\n  dev: {id: 7}\n")
    assert config.hosts(c) == ["box"] and config.host(c, "express") == "box" and config.address(c, "express") == "10.0.0.2"
    assert "BRIDGE" not in config.services_env(c) and "bridge" not in config.services_env(c)["COMPOSE_PROFILES"]
    # When a world of its own group runs on box2
    c = conf(tmp_path, "host: box\naddress: 10.0.0.2\nseats: {serve: true}\nworlds:\n  express: {id: 6}\n"
                       "  trial: {id: 10, host: box2, address: 10.0.0.3, rl_members: true, preset: express}\n")
    t = keys(config.render(c, "trial"))
    # Then it is listed, dialled and called at box2's address, and reaches the services' machine for seats, fights and the wiki
    assert config.hosts(c) == ["box", "box2"] and config.host(c, "trial") == "box2"
    assert '"10|trial|10.0.0.3||trial||6"' in config.world_list(c) and config.client(c, "trial")["ip_address"] == "10.0.0.3"
    assert config.services_env(c)["OSRS_MCP_URL_TRIAL"] == "http://10.0.0.3:7800/mcp"
    assert t["rl_fight_url"] == '"http://10.0.0.2:7830"' and t["rl_fight_world"] == '"http://10.0.0.3:7800/mcp"'
    assert t["rl_seats_url"] == '"http://10.0.0.2:7840"' and config.client(c, "trial")["wiki_url"] == "http://10.0.0.2:7810"
    # and the services' machine still answers on its ports, through the bridge
    assert config.services_env(c)["BRIDGE"] == "43604=10.0.0.3:43604 53604=10.0.0.3:53604 7800=10.0.0.3:7800"
    assert "bridge" in config.services_env(c)["COMPOSE_PROFILES"]
    # while express keeps the fight server on its own network
    assert keys(config.render(c, "express")).get("rl_fight_url") is None


def test_a_world_on_another_host_needs_its_address(tmp_path):
    with pytest.raises(SystemExit, match="address"):
        conf(tmp_path, "host: box\nworlds:\n  express: {id: 6, host: box2}\n")


def test_an_account_groups_worlds_share_one_machine(tmp_path):
    # Beta on box2 while express's database stays on box would split the group: refused
    with pytest.raises(SystemExit, match="runs where express does"):
        conf(tmp_path, "host: box\nworlds:\n  express: {id: 6}\n  beta: {id: 9, host: box2, address: 10.0.0.3}\n")
    # the whole group moved together is fine
    c = conf(tmp_path, "host: box\nworlds:\n  express: {id: 6, host: box2, address: 10.0.0.3}\n  beta: {id: 9, host: box2, address: 10.0.0.3}\n")
    assert config.hosts(c) == ["box", "box2"]


def test_a_world_pinned_to_cores_gets_them_and_the_others_keep_none(tmp_path):
    # Given express pinned to two cores on a host that also runs the tests, and normal left free
    c = conf(tmp_path, "test_cpuset: 0-3,6-9\nworlds:\n  express: {id: 6, cpuset: \"4-5,10-11\"}\n  normal: {id: 5}\n")
    # Then express's compose environment names its cores, normal's names none, and the cpuset is no server setting
    assert config.env(c, "express")["CPUSET"] == "4-5,10-11" and "CPUSET" not in config.env(c, "normal")
    assert "cpuset" not in keys(config.render(c, "express"))
    assert config.get(c, "test_cpuset") == "0-3,6-9"


def test_the_website_lists_the_public_worlds_and_signs_up_on_their_account_home(tmp_path):
    # Given the four public worlds and the dev world, and the website's links
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6, host: worlds, address: 10.0.0.5}\n  dev: {id: 7}\n  normal: {id: 5, host: worlds, address: 10.0.0.5}\n"
                       "  beta: {id: 9, host: worlds, address: 10.0.0.2}\n  quest: {id: 8, host: worlds, address: 10.0.0.2}\n"
                       "web: {wiki_url: 'https://wiki.example/'}\n")
    w = config.web_config(c)
    # Then it lists the public worlds in the hopper's order, never the dev world, each at its own agent layer (worlds on
    # another machine at their address; on the services' own host by container name, as the domain's test has it)
    assert [(x["id"], x["name"], x["url"], x["home"]) for x in w["worlds"]] == [
        (5, "Normal", "http://10.0.0.5:7795", False), (6, "Express", "http://10.0.0.5:7796", True),
        (8, "Quest", "http://10.0.0.2:7798", False), (9, "Beta", "http://10.0.0.2:7799", False)]
    # And each says what it is and the boards it keeps: rankings on the two main worlds, the speedruns on Questing, none on Beta
    assert all(x["about"] for x in w["worlds"])
    assert [x["boards"] for x in w["worlds"]] == [["skills", "wealth"], ["skills", "wealth"], ["speedruns"], []]
    # And the live map shows the players' worlds, never Beta (nor the dev world, which is not listed at all)
    assert [x["map"] for x in w["worlds"]] == [True, True, True, False]
    # And accounts are made on Express, whose database Normal shares; the links are config's, the reels empty until set
    assert w["signup"] == "http://10.0.0.5:7796"
    # And a player's own AI is offered where the world lets every account's play: its /mcp as the internet reaches it
    assert [x["mcp"] for x in w["worlds"]] == [""] * 4
    ai = conf(tmp_path, "address: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6, copilot_for_all: true}\n  quest: {id: 8}\n")
    assert [x["mcp"] for x in config.web_config(ai)["worlds"]] == ["https://w6.play.example.org/mcp", ""]
    assert w["links"]["wiki"] == "https://wiki.example" and w["links"]["mcp"] == "https://wiki.example/w/Connect_your_AI"
    assert w["reels"] == {"player": "", "research": ""}
    assert config.services_env(c)["WEB_PORT"] == 7850


def test_a_domain_puts_the_http_surfaces_behind_tls(tmp_path):
    # Given a public host with a domain and two worlds
    c = conf(tmp_path, "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n  normal: {id: 5}\n")
    # Then the downloadable client is sent to the proxy's names, the game to the address, and tooling keeps the port itself
    client = config.friends(c)
    assert client["ip_address"] == "play.example.org" and client["copilot_url"] == "https://w6.play.example.org"
    assert client["wiki_url"] == "https://wiki.example.org" and client["update_check"] is True and client["site_url"] == "https://example.org"
    # its updates and the zips come from the proxy's disk, never through a world or the website
    assert client["update_url"] == "https://example.org/client" and config.web_config(c)["downloads"] == "/client/{build}/{file}"
    assert config.downloads_url(c) == "https://example.org/download/" and config.get(c, "releases_repo") == ""
    assert config.get(c, "mac_sign_id") == ""  # no Developer ID named: the Mac app ships unsigned
    # and with the public repository's releases turned on, the website's zips are that build's release's files
    r = conf(tmp_path, "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n"
             "web: {repo: 'https://github.com/someone/osrs-academy', releases: true}\n")
    assert config.get(r, "releases_repo") == "someone/osrs-academy"
    assert config.web_config(r)["downloads"] == "https://github.com/someone/osrs-academy/releases/download/client-{build}/{file}"
    assert config.services_env(c)["OSRS_MCP_URL_EXPRESS"] == "http://play.example.org:7796/mcp" and config.wiki_url(c) == "https://wiki.example.org"
    assert config.web_config(c)["links"]["wiki"] == "https://wiki.example.org" and config.web_config(c)["signup"] == "http://academy-express-server-1:7796"
    # and the proxy serves the website, the wiki and, of each world, what a player's client and AI ask of it
    sites = config.caddyfile(c)
    assert "tls" in config.services_env(c)["COMPOSE_PROFILES"]
    # with its admin API on no port (a program on the host could rewrite the sites through it) but a socket in its own
    # container, for the reload of a changed Caddyfile; and the wiki's safety headers
    head = "{\n\tadmin unix//run/caddy-admin.sock\n\tpersist_config off\n}\n\n"
    assert sites.startswith(head) and sites.count("admin") == 2
    wiki = sites.split("wiki.example.org {\n", 1)[1].split("\n}\n", 1)[0]
    assert all(f"\theader {h}\n" in wiki for h in ("X-Content-Type-Options nosniff", "X-Frame-Options DENY", "Referrer-Policy same-origin"))
    web = sites.removeprefix(head).split("wiki.example.org {")[0]
    assert web.startswith("example.org, www.example.org {\n") and "\thandle {\n\t\treverse_proxy 127.0.0.1:7850\n\t}\n}\n" in web
    # with the client's files and the released models' from its own disk: only those, by name, no folder listed, and a
    # request for anything else there never reaches a file
    assert "handle @files {\n\t\troot * /srv\n" in web and "\t\t\tfile_server\n\t\t\trespond 404\n" in web and "browse" not in sites
    assert sites.count("file_server") == 1 and web.index("handle @files") < web.index("reverse_proxy")
    served = re.compile(re.search(r"@files path_regexp (\S+)\n", web).group(1))
    assert all(served.search(p) for p in ("/client/version.json", "/client/abc1234/client.jar", "/client/abc1234-dirty/client.jar",
                                          "/client/abc1234/osrs-academy-windows-x64.zip", "/client/abc1234/osrs-academy-mac.zip",
                                          "/research/files/index.json", "/research/files/models/r39.pt", "/research/files/SHA256SUMS"))
    for path in ("/client", "/client/", "/client/abc1234", "/client/abc1234/", "/client/abc1234/client.jar.sig", "/client/.version.json.Xy12ab",
                 "/client/abc1234/.client.jar.Xy12ab", "/client/ships.jsonl", "/client/abc1234/sub/client.jar", "/client/abc1234/secrets.env",
                 "/client/abc1234/other.zip", "/clientx/version.json", "/research/files", "/research/files/", "/research/view/x.md", "/api/downloads"):
        assert not served.search(path), path
    # each kept as long as it may be (a build's files a day, the version that names the build half a minute), by its type
    for line in ('header /client/* Cache-Control "public, max-age=86400"', 'header /client/version.json Cache-Control "public, max-age=30"',
                 "header X-Content-Type-Options nosniff", "header @jar Content-Type application/java-archive", "header @zip Content-Disposition attachment",
                 'header @text Content-Type "text/plain; charset=utf-8"', "header @weights Content-Type application/octet-stream"):
        assert f"\t\t\t{line}\n" in web and web.index(line) < web.index("file_server"), line
    # (a header line's first word is a matcher only as a path from / or a named one: `header *.zip ...` set nothing)
    for named in ("@jar path */client.jar", "@zip path *.zip", "@text path *.md */SHA256SUMS", "@weights path *.pt"):
        assert f"\t{named}\n" in web, named
    assert not re.search(r"header (?![/@])\S+ \S+ \S+ \S", web)
    assert web.index('max-age=300"') < web.index('max-age=86400"') < web.index('max-age=30"')  # in a route: the narrower one last, so it stands
    assert "wiki.example.org {\n\theader X-Content-Type-Options nosniff\n" in sites and "\treverse_proxy 127.0.0.1:7810\n}" in sites
    assert "w6.play.example.org, play.example.org {" in sites and "w5.play.example.org {" in sites
    assert "reverse_proxy @public 127.0.0.1:7795" in sites and sites.count("respond 404") == 3
    # a world restarting (its port closed) is a 503 that says when to call again, as JSON-RPC, never a bare 502
    play = sites.split("w5.play.example.org {")[1]
    assert "\thandle_errors {\n\t\t@down expression `{err.status_code} >= 502 && {err.status_code} <= 504`\n" in play
    assert f"header @down Retry-After {config.RESTART_RETRY_S}\n" in play and "header @down Content-Type application/json\n" in play
    down = json.loads(re.search(r"respond @down `(.*)` 503\n", play).group(1))
    assert down["id"] is None and down["error"]["data"] == {"restarting": True, "retry_after": config.RESTART_RETRY_S}
    assert "handle_errors" not in web and sites.count("handle_errors") == 2
    # and a world published on loopback only (the dev world: fixtures and dev commands) gets no name from the proxy
    dev = conf(tmp_path, "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n  dev: {id: 7, bind: 127.0.0.1}\n")
    assert "w7.play" not in config.caddyfile(dev) and "w6.play.example.org" in config.caddyfile(dev)
    assert "w7.play.example.org" not in config.monitor(dev, "rs")["tls"]
    public = config.PUBLIC_PATHS.split()
    assert {"/mcp", "/connect", "/api/mcp-token*", "/api/client/*", "/api/login-token*", "/api/world", "/api/bugreport*"} <= set(public)
    # the AI Spectator's view of a player's own co-pilot session (the world checks their session key): a 404 at the proxy
    # left the plugin blank on the public worlds
    assert "/api/copilot/spectate" in public
    # and so is every path the client calls on its world (/api/page/ is the wiki's, the preset passes by its own rule)
    called = {p.rstrip("/") for f in (ROOT / "client/src/main/java").rglob("*.java") for p in re.findall(r'"(/api/[a-z/-]+)', f.read_text())}
    assert {"/api/route", "/api/questing/run", "/api/quest-helper"} <= called
    assert not [p for p in called - {"/api/page", "/api/world/preset"} if not any(fnmatch.fnmatch(p, q) for q in public) and not p.startswith("/api/beta/")]
    # the owner panel's staff route, exactly (an owner's session and login secret, the world checks)
    assert "/api/world/staff" in public and not [p for p in public if "staff" in p and p != "/api/world/staff"]
    # never the operator's: no path of theirs is passed, and a request with the operator token is refused first
    assert not [p for p in public if p != "/api/world/staff" and any(x in p for x in ("metrics", "staff", "update", "signup", "preset", "/api/live", "/api/world/"))]
    assert sites.index("respond @operator 403") < sites.index("reverse_proxy @public") and "header X-Academy-Token *" in sites
    # and under its old name, which the worlds still take
    assert sites.index("respond @operator_old 403") < sites.index("reverse_proxy @public") and "@operator_old header X-Lab-Token *" in sites
    # an operator's cookie is dropped before the world, never passed (nor a blank 403 page for its browser)
    assert sites.index("request_header -Cookie") < sites.index("reverse_proxy @public") and "path /api/world/preset\n\t\tmethod GET" in sites
    # a path with a . or .. element or an empty one, as sent (/metrics/../api/world matched /api/world), is refused first
    assert "@unplain expression `{http.request.orig_uri.path}.matches(" in sites and sites.index("respond @unplain 400") < sites.index("reverse_proxy @public")
    unplain = re.compile(re.search(r'matches\("(.*)"\)`', sites).group(1))
    assert all(unplain.search(p) for p in ("/metrics/../api/world", "/api/world/staff/./x", "/metrics//api/world", "/health/.."))
    assert not any(unplain.search(p) for p in ("/api/world", "/api/prices/a..b", "/mcp/tools", "/api/client/jar"))
    # When no domain is named: no proxy, the ports themselves
    c = conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n")
    assert "tls" not in config.services_env(c)["COMPOSE_PROFILES"] and config.client(c, "express")["copilot_url"] == "http://10.0.0.2:7796"
    assert config.caddyfile(c) == ""
    # and the zips are the world's own, the client's updates too
    assert config.web_config(c)["downloads"] == "http://10.0.0.2:7796/api/client/download/{key}" and "update_url" not in config.friends(c)


def test_every_world_of_a_public_host_signs_in_under_the_groups_name(tmp_path):
    # Given a public host whose Express is named for the site, and a world with a name of its own
    c = conf(tmp_path, 'host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6, name: "OSRS Academy"}\n  normal: {id: 5}\n')
    # Then each world's sign-in pages name the group, not the world
    assert config.table(c, "normal")["site_name"] == config.table(c, "express")["site_name"] == "OSRS Academy"
    assert config.table(c, "normal")["name"] == "Normal"
    # and a host with no domain keeps each world's own name
    assert "site_name" not in config.table(conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n"), "express")


def test_the_proxy_passes_the_mcp_sign_in_and_the_agents_routes_by_their_exact_paths(tmp_path):
    # Given a public host
    c = conf(tmp_path, "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n")
    # When the proxy's sites are written
    sites = config.caddyfile(c)
    public = re.search(r"@public path (.*)\n", sites).group(1).split()
    # Then every route of the MCP sign-in reaches the world, each by its exact path (no prefix opens a neighbour)
    oauth = config.OAUTH_PATHS.split()
    assert {"/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp", "/.well-known/oauth-authorization-server",
            "/register", "/authorize", "/token", "/revoke", "/device_authorization", "/device", "/api/agents", "/api/agents/token",
            "/api/agents/beat", "/api/agents/say", "/api/agents/stop", "/api/agents/pause", "/api/agents/resume", "/api/agents/lines",
            "/api/agents/mine", "/api/agents/mine/pause", "/api/agents/mine/resume", "/api/agents/mine/stop", "/api/agents/mine/bank", "/api/agents/mine/near",
            "/api/agents/mine/quests", "/api/agents/mine/idle", "/api/agents/mine/fleet", "/api/agents/mine/groups", "/api/agents/mine/order"} == set(oauth) and set(oauth) <= set(public)
    assert not [p for p in oauth if "*" in p]
    # and it rides on no cookie: the proxy still drops them all, the operator's token is still refused first
    assert sites.index("request_header -Cookie") < sites.index("reverse_proxy @public") and sites.index("respond @operator 403") < sites.index("reverse_proxy @public")
    unplain = re.compile(re.search(r'matches\("(.*)"\)`', sites).group(1))
    assert not any(unplain.search(p) for p in oauth)


def test_a_public_host_keeps_the_viewer_and_seats_on_loopback_and_runs_no_residents(tmp_path):
    # Given a public host as the AWS one is configured: games on every interface, the review tools on loopback
    public = "domain: example.org\naddress: play.example.org\nbind: 0.0.0.0\nworlds:\n  express: {id: 6}\n"
    e = config.services_env(conf(tmp_path, public + "viewer: {bind: 127.0.0.1}\nseats: {serve: true, bind: 127.0.0.1}\n"))
    assert (e["BIND"], e["VIEWER_BIND"], e["SEATS_BIND"]) == ("0.0.0.0", "127.0.0.1", "127.0.0.1")
    # Then one left to follow bind (every interface) is refused, the seat server only when it is served
    for wide in ("", "viewer: {bind: 0.0.0.0}\n", "viewer: {bind: 127.0.0.1}\nseats: {serve: true}\n"):
        with pytest.raises(SystemExit, match="off the internet"):
            conf(tmp_path, public + wide)
    conf(tmp_path, public + "viewer: {bind: 127.0.0.1}\nseats: {bind: 0.0.0.0}\n")
    # And residents (model-written code beside the operator token) only with the explicit override
    with pytest.raises(SystemExit, match="no residents"):
        conf(tmp_path, public + "viewer: {bind: 127.0.0.1}\nagents: {residents: true}\n")
    assert conf(tmp_path, public + "viewer: {bind: 127.0.0.1}\nagents: {residents: true, residents_on_public: true}\n")["agents"]["residents"]
    assert conf(tmp_path, "bind: 0.0.0.0\nagents: {residents: true}\nworlds:\n  express: {id: 6}\n")["agents"]["residents"]  # no domain: a LAN host
    # And an address plays five accounts a day there, a home host's load test a thousand, and config may say otherwise
    assert config.table(conf(tmp_path, public + "viewer: {bind: 127.0.0.1}\n"), "express")["daily_accounts_per_ip"] == 5
    assert config.table(conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n"), "express")["daily_accounts_per_ip"] == 1000
    assert config.table(conf(tmp_path, public + "viewer: {bind: 127.0.0.1}\ndefaults: {daily_accounts_per_ip: 9}\n"), "express")["daily_accounts_per_ip"] == 9


def test_the_website_mails_through_the_configured_sender_and_none_unless_named(tmp_path):
    # Given no mail block, Then the website has no sender (recovery is closed), and its links lead to the site's own address
    w = config.web_config(conf(tmp_path, "address: 10.0.0.2\nworlds:\n  express: {id: 6}\n"))
    assert w["mail"] == {} and w["site"] == "http://10.0.0.2:7850"
    # Given a domain and Amazon SES, Then mail leaves by the region's SMTP endpoint with STARTTLS, from no-reply@<domain>
    c = conf(tmp_path, "domain: example.org\nmail: {backend: ses}\nworlds:\n  express: {id: 6}\n")
    w = config.web_config(c)
    assert w["site"] == "https://example.org"
    assert w["mail"] == {"backend": "ses", "from": "no-reply@example.org", "name": "OSRS Academy", "host": "email-smtp.us-east-1.amazonaws.com", "port": 587, "starttls": True}
    # And any SMTP server can be named instead; the log backend needs nothing; no secret is ever in the config
    c = conf(tmp_path, "mail: {backend: smtp, host: smtp.example.net, port: 2587, from: 'game@example.net'}\nworlds:\n  express: {id: 6}\n")
    assert config.web_config(c)["mail"] == {"backend": "smtp", "from": "game@example.net", "name": "OSRS Academy", "host": "smtp.example.net", "port": 2587, "starttls": True}
    assert config.mail_config(conf(tmp_path, "mail: {backend: log}\nworlds:\n  express: {id: 6}\n")) == {"backend": "log", "from": "", "name": "OSRS Academy"}
    # And a backend that is not one, or a sender with no address to send from, is refused
    for bad in ("mail: {backend: sendgrid}", "mail: {backend: ses}", "mail: {backend: smtp, from: 'a@b.example'}"):
        with pytest.raises(SystemExit):
            config.mail_config(conf(tmp_path, bad + "\nworlds:\n  express: {id: 6}\n"))


def test_a_registry_names_each_image_and_without_one_a_host_builds_under_the_local_names(tmp_path):
    # Given no registry, Then the images are the ones a host builds itself: academy:<sha> and the services' untagged names
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    assert config.get(c, "registry") == "" and config.get(c, "build_host") == ""
    assert [config.image(c, t, "abc1234") for t in ("server", "wiki", "viewer", "web", "camera")] == ["academy:abc1234", "academy-wiki", "academy-viewer", "academy-web", "academy-camera"]
    # Given a registry and the machine that builds for it, Then each image is its repository's tag for the commit
    r = "123456789012.dkr.ecr.us-east-1.amazonaws.com"
    ecr = f"registry: {r}\nbuild_host: box2\nworlds:\n  express: {{id: 6}}\n"
    c = conf(tmp_path, ecr)
    assert config.get(c, "registry") == r and config.get(c, "build_host") == "box2"
    assert [config.image(c, t, "abc1234") for t in ("server", "viewer", "web", "camera")] == [f"{r}/academy:abc1234", f"{r}/academy-viewer:abc1234", f"{r}/academy-web:abc1234", f"{r}/academy-viewer:camera-abc1234"]
    # And the wiki's tag also tells its build arguments (the public addresses written into its pages): one config's
    # wiki is never another's, and the same config's is found again
    wiki = config.image(c, "wiki", "abc1234")
    assert wiki.startswith(f"{r}/academy-wiki:abc1234-") and len(wiki.rsplit("-", 1)[1]) == 8 and wiki == config.image(conf(tmp_path, ecr), "wiki", "abc1234")
    public = conf(tmp_path, "domain: example.org\n" + ecr)
    assert config.wiki_args(public) == {"AGENT_URL": "https://w6.play.example.org", "DOWNLOADS_URL": "https://example.org/download/", "MAP_URL": "https://example.org/map"}
    assert "MAP_URL" not in config.wiki_args(c)  # no website, no live map to link the pages' tiles to
    assert config.image(public, "wiki", "abc1234") != wiki and config.image(public, "web", "abc1234") == f"{r}/academy-web:abc1234"
    # And a registry with nobody to build for it, or one that is not ECR's name, is refused
    for bad in (f"registry: {r}", f"registry: {r}\nbuild_host: local", "registry: docker.io/someone\nbuild_host: box2"):
        with pytest.raises(SystemExit, match="registry"):
            conf(tmp_path, bad + "\nworlds:\n  express: {id: 6}\n")


def test_the_research_half_is_published_images_and_its_tests_run_only_with_a_test_host(tmp_path, monkeypatch):
    # Given the example's form (everything on this machine) and the commits `just research publish` pinned (none for agents)
    pins = tmp_path / "published.json"
    pins.write_text('{"rl": "abc1234", "agents": ""}')
    monkeypatch.setattr(config, "PINS", pins)
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    # Then the gate leaves the research half out, and each image is the host's own build of its pinned commit, or none
    assert config.get(c, "research") == "" and [config.published(c, n) for n in config.PUBLISHED] == ["academy-rl:abc1234", ""]
    # Given a test host and a registry, Then the gate runs it, and the images are the registry's tag of that commit (its
    # tags are immutable: never one that moves), unless config.yaml names another
    r = "123456789012.dkr.ecr.us-east-1.amazonaws.com"
    c = conf(tmp_path, f"test_host: hp\nregistry: {r}\nbuild_host: hp\nimages: {{agents: {r}/academy-agents:0ff1ce0}}\nworlds:\n  express: {{id: 6}}\n")
    assert config.get(c, "research") == "true" and config.published(c, "rl") == f"{r}/academy-rl:abc1234" and config.published(c, "agents") == f"{r}/academy-agents:0ff1ce0"
    assert config.get(conf(tmp_path, "test_host: hp\nresearch: false\nworlds:\n  express: {id: 6}\n"), "research") == ""


def test_a_pin_with_its_digest_is_pulled_by_the_digest_and_a_pin_that_is_not_one_is_refused(tmp_path, monkeypatch):
    # Given a registry and a pin that carries the digest `just research publish` pushed (a tag a lifecycle rule expired
    # can be pushed again by whoever holds the push key; the digest can't be)
    r = "123456789012.dkr.ecr.us-east-1.amazonaws.com"
    digest = "sha256:" + "ab" * 32
    pins = tmp_path / "published.json"
    monkeypatch.setattr(config, "PINS", pins)
    c = conf(tmp_path, f"registry: {r}\nbuild_host: hp\nworlds:\n  express: {{id: 6}}\n")
    pins.write_text(json.dumps({"rl": f"abc1234@{digest}"}))
    # Then the deploy pulls that digest, and a host without the registry builds the commit's tag as before
    assert config.published(c, "rl") == f"{r}/academy-rl@{digest}"
    assert config.published(conf(tmp_path, "worlds:\n  express: {id: 6}\n"), "rl") == "academy-rl:abc1234"
    # And a pin that is not a commit (with its digest) never reaches the shell lines it is put into (stack.sh, over ssh)
    for bad in ("x;touch /tmp/p", "abc1234 ", "ABC1234", "abc1234@sha256:short", "abc12"):
        pins.write_text(json.dumps({"rl": bad}))
        with pytest.raises(SystemExit, match="published.json"):
            config.published(c, "rl")


def test_a_pinned_image_is_stale_once_its_folder_moves_past_the_pin(tmp_path, monkeypatch):
    # Given a repository whose research/rl is pinned at its first commit
    import subprocess
    git = lambda *a: subprocess.run(["git", "-C", str(tmp_path), *a], check=True, capture_output=True, text=True).stdout.strip()
    git("init", "-q", "-b", "main"); git("config", "user.email", "t@t"); git("config", "user.name", "t")
    (tmp_path / "research/rl").mkdir(parents=True); (tmp_path / "research/rl/fight.json").write_text("{}")
    git("add", "."); git("commit", "-qm", "rl"); pin = git("rev-parse", "--short", "HEAD")
    pins = tmp_path / "published.json"
    pins.write_text(json.dumps({"rl": f"{pin}@sha256:" + "ab" * 32, "agents": ""}))
    monkeypatch.setattr(config, "ROOT", tmp_path); monkeypatch.setattr(config, "PINS", pins)
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    # Then it is current, and so it stays when only another folder moves; an image pinned nowhere is never stale
    assert config.stale(c, "rl", "main") == "" and config.stale(c, "agents", "main") == ""
    (tmp_path / "server.txt").write_text("x"); git("add", "."); git("commit", "-qm", "server")
    assert config.stale(c, "rl", "main") == ""
    # When research/rl moves, Then the pin is behind main and says since when
    (tmp_path / "research/rl/fight.json").write_text('{"model": "new"}'); git("commit", "-qam", "model")
    assert config.stale(c, "rl", "main") == f"research/rl moved since {pin}"
    # And a pin that is no commit here is stale too, unless config.yaml names the image itself
    pins.write_text(json.dumps({"rl": "d96e2fcb0"}))
    assert config.stale(c, "rl", "main") == "its pin d96e2fcb0 is no commit here"
    assert config.stale(conf(tmp_path, "images: {rl: academy-rl:mine}\nworlds:\n  express: {id: 6}\n"), "rl", "main") == ""
    # And the agents image waits while this config runs neither residents nor a co-pilot
    pins.write_text(json.dumps({"agents": "d96e2fcb0"}))
    assert config.stale(conf(tmp_path, "agents: {residents: false, copilot: false}\nworlds:\n  express: {id: 6}\n"), "agents", "main") == ""
    assert config.stale(conf(tmp_path, "agents: {residents: true}\nworlds:\n  express: {id: 6}\n"), "agents", "main") == "its pin d96e2fcb0 is no commit here"


def test_a_host_without_the_rl_pool_stands_the_champions_wall(tmp_path):
    # Given the public host's form with rl_wall naming its express world
    c = conf(tmp_path, "rl_image: true\nrl_wall: express\nworlds:\n  express: {id: 6}\n")
    env = config.services_env(c)
    # Then the wall's arena runs, asking that world by name on its network, from the wall's run
    assert "rl-arena" in env["COMPOSE_PROFILES"].split(",")
    assert env["WALL_URL"] == "http://academy-express-server-1:7796" and env["WALL_RUN"] == "wall"
    # and the deploy copies that run's wall.json (its stretches) beside the one model; rl_wall_run names another run
    assert config.rl_files(c)[-1] == "wall/wall.json"
    c2 = conf(tmp_path, "rl_image: true\nrl_wall: express\nrl_wall_run: duel-mixed\nworlds:\n  express: {id: 6}\n")
    assert config.services_env(c2)["WALL_RUN"] == "duel-mixed" and config.rl_files(c2)[-1] == "duel-mixed/wall.json"
    # and the service is the image's, low weight, capped, no port, no ladder, the one model at every place
    s = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())["services"]["rlarena"]
    assert s["profiles"] == ["rl-arena"] and s["image"] == "academy-rl" and s["cpu_shares"] <= 256 and s["mem_limit"] == "1g"
    assert s["ports"] == [] and "--ladder-url" not in s["command"][-1] and "--model model" in s["command"][-1]
    # while without rl_image (a GPU host runs its own arenas: research/rl/pool.sh arena) nothing of it
    c = conf(tmp_path, "rl_wall: express\nworlds:\n  express: {id: 6}\n")
    assert "rl-arena" not in config.services_env(c)["COMPOSE_PROFILES"].split(",") and "WALL_URL" not in config.services_env(c)


def test_the_houses_bench_bots_play_the_named_worlds_ladder_sandboxed(tmp_path):
    # Given the public host's form with ladder_bots naming its express world
    c = conf(tmp_path, "rl_image: true\nladder_bots: express\nworlds:\n  express: {id: 6}\n")
    env = config.services_env(c)
    # Then the Bench bots' runner plays that world's Ladder, asking it by name on its network with the research token
    assert "ladder-bots" in env["COMPOSE_PROFILES"].split(",") and env["LADDER_BOTS_URL"] == "http://academy-express-server-1:7796"
    s = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())["services"]["ladderbots"]
    assert s["image"] == "academy-rl" and s["cpu_shares"] <= 128 and s["mem_limit"] == "2g" and s["ports"] == []
    assert s["secrets"][0]["source"] == "research_token" and "--token-file /tmp/token" in s["command"][-1]
    # with the right to give each bot a network of its own and nothing more, the bots read-only
    assert s["cap_add"] == ["SYS_ADMIN"] and s["volumes"] == ["${DATA_DIR}/ladder-bots:/bots:ro"]
    # and without it named, nothing of it
    c = conf(tmp_path, "rl_image: true\nworlds:\n  express: {id: 6}\n")
    assert "ladder-bots" not in config.services_env(c)["COMPOSE_PROFILES"].split(",") and "LADDER_BOTS_URL" not in config.services_env(c)


def test_rl_true_is_the_rl_services_on_the_cpu_from_the_released_model(tmp_path):
    # Given a walk-up config: one key
    c = conf(tmp_path, "rl: true\nworlds:\n  express: {id: 6}\n  dev: {id: 7}\n")
    env = config.services_env(c)
    # Then the image's seat and fight servers and the wall run, the model fetched from the release
    assert {"rl-seats", "rl-fight", "rl-arena"} <= set(env["COMPOSE_PROFILES"].split(","))
    assert config.get(c, "rl_runs_from") == config.RELEASE_URL and env["WALL_URL"] == "http://academy-express-server-1:7796"
    # and every world fills its groups with RL members and its duels with RL bots, unless config says otherwise
    express = keys(config.render(c, "express"))
    assert express["rl_fight_url"] == '"http://rlfight:7830"' and express["rl_bots_duel"] == "true"
    # and the seat server plays every minigame the model has a live seat in, which the worlds are told
    assert env["SEATS_POLICIES"] == "--policy default=model " + " ".join(f"--game {g}=model" for g in config.SEAT_GAMES)
    assert express["rl_seats_games"] == '"stealingcreation,fog,castlewars,pit,bounty,wild"'
    c = conf(tmp_path, "rl: true\ndefaults: {rl_bots_duel: false}\nworlds:\n  express: {id: 6}\n")
    assert keys(config.render(c, "express"))["rl_bots_duel"] == "false"


def test_a_world_reads_rl_runs_read_only_and_writes_only_the_walls_match_requests(tmp_path):
    # Given a world's compose file and its environment
    server = yaml.safe_load((ROOT / "deploy/docker/world.yml").read_text())["services"]["server"]
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    assert config.env(c, "express")["WALL_RUN"] == "wall"
    # Then rl-runs (the RL containers load checkpoints and written bots from it) is read-only, and the only writable
    # mounts under it are the wall run's match queue and stops
    runs = [v for v in server["volumes"] if v.startswith("../rl-runs")]
    assert runs[0] == "../rl-runs:/app/server/data/rl-runs:ro"
    assert runs[1:] == [f"../rl-runs/${{WALL_RUN:-wall}}/matches/{d}:/app/server/data/rl-runs/${{WALL_RUN:-wall}}/matches/{d}" for d in ("queue", "stop")]
    # and the browser transport's port, off on every world, is not published (the ports are the net container's, whose
    # network the server runs in)
    services = yaml.safe_load((ROOT / "deploy/docker/world.yml").read_text())["services"]
    assert server["network_mode"] == "service:net" and "ports" not in server
    assert not any("WS_PORT" in p for p in services["net"]["ports"])


def test_a_world_stopping_has_time_to_save_every_player():
    # Docker's own 10 s killed a world mid-shutdown: a player not yet saved kept a Grand Exchange trade twice
    server = yaml.safe_load((ROOT / "deploy/docker/world.yml").read_text())["services"]["server"]
    assert server["stop_grace_period"] == "90s"


def test_the_public_images_the_worlds_run_are_pinned_by_digest():
    # a tag can be moved under us; a digest cannot
    for f, service in (("world.yml", "db"), ("world.yml", "net"), ("services.yml", "tls")):
        image = yaml.safe_load((ROOT / "deploy/docker" / f).read_text())["services"][service]["image"]
        assert "@sha256:" in image, (f, image)

def test_a_public_config_without_its_own_login_key_is_refused_for_builds(tmp_path):
    # Given a public host's config (a domain) with no login_modulus, then with one, and a home config with none
    public = conf(tmp_path, "domain: example.org\nworlds:\n  express: {id: 6}\n")
    keyed = conf(tmp_path, "domain: example.org\nlogin_modulus: '1234'\nworlds:\n  express: {id: 6}\n")
    home = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    # Then only the first is refused
    assert "login_modulus" in config.login_key_check(public)
    assert config.login_key_check(keyed) == "" and config.login_key_check(home) == ""
    # and so is a host without a domain whose world other machines reach, and that world is told it must have its own key
    lan = conf(tmp_path, "bind: 0.0.0.0\nworlds:\n  express: {id: 6}\n")
    assert "publishes express beyond loopback" in config.login_key_check(lan)
    assert config.env(lan, "express")["LOGIN_KEY_REQUIRED"] == "1" and config.env(home, "express")["LOGIN_KEY_REQUIRED"] == ""


def test_a_world_behind_the_tls_proxy_believes_only_the_proxys_forwarded_address(tmp_path):
    # Given a public host (a domain: Caddy in front, the agent ports on loopback) and a home config
    public = conf(tmp_path, "domain: example.org\nagent_bind: 127.0.0.1\nworlds:\n  express: {id: 6}\n")
    home = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    # Then the public world takes X-Forwarded-For from Docker's networks (where the proxy's requests come from), under
    # [world], and the home world from nobody
    rendered = config.render(public, "express")
    assert keys(rendered)["trusted_proxies"] == '"172.16.0.0/12"'
    assert rendered.index("trusted_proxies") > rendered.index("[world]")
    assert "trusted_proxies" not in keys(config.render(home, "express"))


def test_no_checkout_compiles_or_tests_on_a_machine_of_players_worlds(tmp_path):
    # Given a public host's config whose tests default to that host, one with a test host of its own, and the dev config
    public = conf(tmp_path, "host: rs\nworlds:\n  express: {id: 6}\n  dev: {id: 7}\n")
    assert "rs runs this config's players' worlds (express)" in config.test_host_check(public, config.get(public, "test_host"))
    tested = conf(tmp_path, "host: rs\ntest_host: box\nworlds:\n  express: {id: 6, host: rs2, address: 10.0.0.2}\n")
    assert config.test_host_check(tested, "box") == "" and "rs2" in config.test_host_check(tested, "rs2") and config.test_host_check(tested, "rs")
    # Then the dev config's own host (the dev world alone) still compiles and tests
    assert config.test_host_check(conf(tmp_path, "host: box\nworlds:\n  dev: {id: 7}\n"), "box") == ""


def test_a_config_players_reach_keeps_its_dev_world_on_loopback(tmp_path):
    # Given a public host whose dev world is published on every interface, and one whose players' world is reached on the LAN
    for text in ("domain: example.org\nbind: 0.0.0.0\nviewer: {bind: 127.0.0.1}\nworlds:\n  express: {id: 6}\n  dev: {id: 7}\n",
                 "bind: 0.0.0.0\nworlds:\n  express: {id: 6}\n  dev: {id: 7}\n"):
        # Then each is refused: anyone there would get every ::command and the harness's characters
        with pytest.raises(SystemExit, match=r"dev: \{bind: 127.0.0.1\}"):
            conf(tmp_path, text)
    # and the dev world on loopback beside them, or a dev world alone on the LAN (the home config: no players), is fine
    assert conf(tmp_path, "domain: example.org\nbind: 0.0.0.0\nviewer: {bind: 127.0.0.1}\nworlds:\n  express: {id: 6}\n  dev: {id: 7, bind: 127.0.0.1}\n")
    assert conf(tmp_path, "bind: 0.0.0.0\nworlds:\n  dev: {id: 7}\n")


def test_a_config_of_the_dev_world_alone_runs_no_site_and_needs_no_live_world(tmp_path):
    # Given the home config: the dev world on another machine, the RL seat server beside it
    c = conf(tmp_path, "host: box\naddress: 10.0.0.1\nagents: {copilot: true}\nseats: {serve: true}\n"
                       "worlds:\n  dev: {id: 7, host: box2, address: 10.0.0.2}\n")
    # Then it is a dev config: no wiki, website, viewer or co-pilot; the seat server and the bridge still on
    assert config.get(c, "dev") == "true" and config.get(c, "dev_worlds") == "dev" and config.get(c, "player_worlds") == ""
    profiles = config.services_env(c)["COMPOSE_PROFILES"].split(",")
    assert "site" not in profiles and "copilot" not in profiles and {"seats", "bridge"} <= set(profiles)
    assert config.monitor(c, "box")["containers"] == [] and config.monitor(c, "box")["http"] == {}
    # and everything the deploy scripts render works without a live world
    assert "fixtures = true" in config.render(c, "dev") and config.friends(c)["world"] == 7
    assert config.web_config(c)["signup"] == "http://10.0.0.2:7797" and config.caddyfile(c) == ""


def test_a_public_config_runs_its_site_and_ships_its_players_worlds_live_first(tmp_path):
    c = conf(tmp_path, "worlds:\n  normal: {}\n  express: {}\n  beta: {}\n  dev: {}\n")
    assert config.get(c, "dev") == "" and config.get(c, "player_worlds") == "express normal beta" and config.get(c, "dev_worlds") == "dev"
    assert "site" in config.services_env(c)["COMPOSE_PROFILES"].split(",")


def example(tmp_path) -> Path:
    """config.yaml as the first `just setup` makes it."""
    (tmp_path / "config.yaml").write_text((ROOT / "config.ai-on.example.yaml").read_text())
    config.CONFIG = tmp_path / "config.yaml"
    return config.CONFIG


def test_world_add_takes_up_the_examples_line_and_the_dev_world_stays_on_loopback(tmp_path):
    # Given a config of the dev world alone: Beta, on Express's accounts, is refused and nothing is written
    conf(tmp_path, "worlds:\n  dev: {id: 7}\n")
    with pytest.raises(SystemExit, match="just world add express first"):
        config.world_add("beta")
    assert config.CONFIG.read_text() == "worlds:\n  dev: {id: 7}\n"
    # When, on the example config, Beta and the dev world are added under the names people say
    path = example(tmp_path)
    assert config.world_add("beta") == "beta" and config.world_add("dev") == "dev"
    # Then each is its example line taken up at its id, the comment kept; the dev world binds loopback whatever `bind` says
    text, c = path.read_text(), config.load()
    assert re.search(r"^  beta: \{id: 9\} +# Beta", text, re.M) and c["worlds"]["beta"]["id"] == 9
    assert config.env(c, "dev")["BIND"] == "127.0.0.1" and "# dev:" not in text
    with pytest.raises(SystemExit, match="already"):
        config.world_add("express")


def test_world_remove_comments_a_world_out_and_keeps_a_groups_home(tmp_path):
    path = example(tmp_path)
    config.world_add("beta")
    # Then Express goes only after the worlds on its accounts, and the last world stays
    with pytest.raises(SystemExit, match="beta plays on express's accounts"):
        config.world_remove("express")
    config.world_remove("beta")
    assert "  # beta: {id: 9}" in path.read_text() and list(config.load()["worlds"]) == ["express"]
    with pytest.raises(SystemExit, match="only world"):
        config.world_remove("express")
    assert config.world_add("beta") == "beta"   # and its line comes back


def test_an_owner_and_the_rl_switch_are_written_into_their_lines(tmp_path):
    path = example(tmp_path)
    config.owner_add("admin_a")
    config.set_key("rl", "true")
    # Then each line keeps its comment and the config reads them
    text, c = path.read_text(), config.load()
    assert re.search(r'^owners: \["admin_a"\] +# accounts', text, re.M) and re.search(r"^rl: true +# the RL", text, re.M)
    assert c["owners"] == ["admin_a"] and c["rl_image"] is True


def test_a_relative_ra_config_is_found_from_a_folders_recipe(tmp_path, monkeypatch):
    # Given a config beside the checkout's root, named relatively, and a recipe running in one of its folders
    (tmp_path / "config.aws.yaml").write_text("host: rs\n")
    (tmp_path / "client").mkdir()
    monkeypatch.chdir(tmp_path / "client")
    # Then the name is found at the root; an absolute one and the default stay as they are
    assert config.config_file("config.aws.yaml", tmp_path) == tmp_path / "config.aws.yaml"
    assert config.config_file(str(tmp_path / "x.yaml"), tmp_path) == tmp_path / "x.yaml"
    assert config.config_file("", tmp_path) == tmp_path / "config.yaml"



def test_the_worlds_the_portal_added_are_merged_with_their_roles_defaults_and_a_stopped_one_left_out(tmp_path):
    # Given the host's added worlds, copied beside the config: Express's second, and a stopped Normal
    (tmp_path / "config.worlds.json").write_text(json.dumps({"express10": {"id": 10, "role": "express", "preset": "classic"},
                                                             "normal11": {"id": 11, "role": "normal", "preset": "authentic", "stopped": True}}))
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    # Then the running one is a world of the config with its role's switches and its own preset; the stopped one is in nothing
    assert list(c["worlds"]) == ["express", "express10"] and config.worlds_file() == tmp_path / "config.worlds.json"
    k = keys(config.render(c, "express10"))
    assert k["preset"] == '"classic"' and k["action_buffer"] == "true" and k["world_id"] == '"10"' and "role" not in k and "stopped" not in k
    assert config.home(c, "express10") == "express10"
    # A role it does not know, or a name the config has, is refused
    (tmp_path / "config.worlds.json").write_text(json.dumps({"x12": {"id": 12, "role": "king"}}))
    with pytest.raises(SystemExit, match="role must be one of"):
        conf(tmp_path, "worlds:\n  express: {id: 6}\n")
    (tmp_path / "config.worlds.json").write_text(json.dumps({"express": {"id": 12}}))
    with pytest.raises(SystemExit, match="express is in config.yaml too"):
        conf(tmp_path, "worlds:\n  express: {id: 6}\n")


def test_the_hosts_json_copy_reads_as_the_yaml_does_and_a_password_can_come_on_stdin(tmp_path):
    import subprocess
    import sys
    (tmp_path / "config.yaml").write_text("host: box\nowners: [boss]\nworlds:\n  express: {id: 6}\n  dev: {id: 7, bind: 127.0.0.1}\n")
    env = {"RA_CONFIG": str(tmp_path / "config.yaml"), "PATH": "/usr/bin:/bin"}
    (tmp_path / "config.json").write_text(subprocess.run([sys.executable, str(ROOT / "deploy/config.py"), "json"], env=env, capture_output=True, text=True, check=True).stdout)
    # When the host's copy is read without PyYAML (python -S), with the password on stdin
    host = {**env, "RA_CONFIG": str(tmp_path / "config.json")}
    out = subprocess.run([sys.executable, "-S", str(ROOT / "deploy/config.py"), "conf", "express", "--db-user", "game", "--db-password", "-"],
                         env=host, input="pw1\n", capture_output=True, text=True, check=True).stdout
    # Then it renders as the YAML does
    assert out == config.render(conf(tmp_path, (tmp_path / "config.yaml").read_text()), "express", "pw1", "game")


def test_a_clone_at_the_default_path_keeps_its_worlds_beside_it(tmp_path, monkeypatch):
    # Given the README's clone, ~/osrs-academy, and the config.yaml just setup copies from the example
    (tmp_path / "config.yaml").write_text((ROOT / "config.ai-on.example.yaml").read_text())
    monkeypatch.setattr(config, "CONFIG", tmp_path / "config.yaml")
    monkeypatch.setattr(config, "ROOT", Path("~/osrs-academy").expanduser().resolve())
    # then the worlds' data goes beside the clone, never into it (stack.sh refuses that)
    assert config.load()["data_dir"] == "~/osrs-academy-data"
    # and a clone anywhere else keeps the default
    monkeypatch.setattr(config, "ROOT", tmp_path)
    assert config.load()["data_dir"] == "~/osrs-academy"


def test_the_discord_player_runs_on_a_public_host_shut_in(tmp_path):
    # Given a public host with the character a Discord server steers
    public = ("domain: example.org\naddress: play.example.org\nviewer: {bind: 127.0.0.1}\nworlds:\n  express: {id: 6}\n"
              "discord_player: {character: pip@express, daily: 3}\n")
    c = conf(tmp_path, public)
    e = config.services_env(c)
    # Then its service and its door run, its limits and its world come from the block
    assert "discord-player" in e["COMPOSE_PROFILES"].split(",") and {"discordplayer", "discorddoor"} <= set(config.services_containers(c))
    assert e["DISCORD_PLAYER_CHARACTER"] == "pip@express" and e["DISCORD_PLAYER_DAILY"] == 3 and "DISCORD_PLAYER_HOURLY" not in e
    assert e["DISCORD_PLAYER_WORLD"] == "http://academy-express-server-1:7796"
    assert e["DISCORD_PLAYER_CAMERA"] == "academy-express-server-1 6 400"
    assert e["DISCORD_PLAYER_MAP_URL"] == "https://example.org/map?follow=pip&world=6"
    # And no other config has it, nor may a home host, a dev world or a key the block does not know
    assert not [k for k in config.services_env(conf(tmp_path, "worlds:\n  express: {id: 6}\n")) if k.startswith("DISCORD_PLAYER")]
    for text in (public.replace("domain: example.org\n", ""), public.replace("pip@express", "pip@dev"), public.replace("daily", "dayly")):
        with pytest.raises(SystemExit, match="discord_player"):
            conf(tmp_path, text)
    # And its container writes one folder, reads its keys, has no token of the operator's, no socket and no way out but the door
    compose = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())
    s, door = compose["services"]["discordplayer"], compose["services"]["discorddoor"]
    assert [v for v in s["volumes"] if not v.endswith(":ro")] == ["${DATA_DIR}/discordplayer:/data"]
    assert s["networks"] == ["discord-inside"] and compose["networks"]["discord-inside"] == {"internal": True}
    # And its camera writes its own cache alone, gives way to the worlds in everything, and is called on the player's network
    camera = compose["services"]["camera"]
    assert [v for v in camera["volumes"] if not v.endswith(":ro")] == ["camera:/work"] and camera["networks"] == ["discord-inside"]
    assert (camera["cpus"], camera["mem_limit"], camera["memswap_limit"], camera["cpu_shares"], camera["oom_score_adj"]) == (1, "768m", "768m", 2, 1000)
    for x in (s, door, camera):
        assert x["read_only"] and x["cap_drop"] == ["ALL"] and x["mem_limit"] and x["cpus"] and x["pids_limit"] and "ports" not in x
        assert "docker.sock" not in str(x) and "TOKEN" not in str(x) and not x["user"].startswith("0")


# what players must not read anywhere while AI play is off (the server's AiPlayTest has the same list)
AI_WORDS = re.compile(r"\bAIs?\b|co-?pilot|\bagents?\b|\bMCP\b|\bClaude\b|ChatGPT|language model", re.I)


NO_AI_PLACEHOLDERS = {
    "<domain>": "example.org", "<smtp host>": "smtp.example", "<world name>": "Example World",
    "<one line about the world>": "A test world.", "<Discord invite URL>": "https://discord.example/invite",
    "<source URL>": "https://source.example", "<source name>": "source", "<update key>": "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8A",
    "<home network>": "192.168.20.0/26", "<world subnet>": "10.43.60.0/24", "<icon file>": "icon.png",
}


def no_ai_sample() -> str:
    """The no-AI sample with each placeholder filled in, as a server's values would be."""
    text = (ROOT / "config.no-ai.example.yaml").read_text()
    for placeholder, value in NO_AI_PLACEHOLDERS.items():
        text = text.replace(placeholder, value)
    return text


def test_the_no_ai_example_runs_with_no_ai_play_anywhere_and_our_own_worlds_keep_it(tmp_path):
    # Given the sample config of a server with AI play off, loaded as its config.yaml
    c = conf(tmp_path, no_ai_sample())
    # Then the proxy passes none of AI play's routes and still the game's own
    assert not config.ai_play(c)
    paths = config.public_paths(c).split()
    for p in paths:
        assert not any(p == a or p.startswith(a) for a in config.AI_PATHS), p
    assert {"/api/characters*", "/api/login-token*", "/api/world"} <= set(paths) and "@public path " + config.public_paths(c) in config.caddyfile(c)
    # And the world is told to refuse it, to hide whom the game flags as in the Wilderness and to write its game feed
    world = keys(config.render(c, "express"))
    assert (world["ai_play"], world["map_hide_wilderness"], world["game_feed"], world["name"]) == ("false", "true", "true", '"Example World"')
    # And the client's login screen opens its Discord; the website is its own, under its name, without AI play's pages
    assert config.client(c, "express")["discord_url"] == "https://discord.example/invite" and config.client(c, "express")["ai_play"] is False
    assert config.client(c, "express")["brand"] == "Example World"
    assert config.wiki_args(c)["AI_PLAY"] == "0"  # its wiki leaves AI play's pages out (wiki/site/build.py)
    # and speaks of its one world alone, under its name (wiki/site/edition.py); not with a second world, nor at another preset's rates
    assert (config.wiki_args(c)["SITE_NAME"], config.wiki_args(c)["ONE_WORLD"]) == ("Example World", "1")
    assert "ONE_WORLD" not in config.wiki_args({**c, "worlds": {**c["worlds"], "normal": {"id": 1}}})
    assert "ONE_WORLD" not in config.wiki_args({**c, "worlds": {"express": {**c["worlds"]["express"], "preset": "express"}}})
    web = config.web_config(c)
    assert (web["name"], web["ai_play"], web["map_hide_wilderness"]) == ("Example World", False, True) and web["mail"]["name"] == "Example World"
    assert set(config.AI_PAGES) <= set(web["hide"]) and "/rl" in web["hide"] and web["worlds"][0]["mcp"] == ""
    assert web["worlds"][0]["about"] == "A test world."
    assert config.wiki_url(c) == "http://academy-services-wiki-1:7810"
    # And this machine keeps its jobs, the world's game feed is posted, and the host check's summary goes at 07:00 its time
    assert (config.get(c, "host_cron"), config.get(c, "game_feed_worlds")) == ("true", "express")
    m = config.monitor(c, "local")
    assert m["thresholds"]["recap_at"] == "07:00" and m["brand"] == "Example World"
    assert m["thresholds"]["discord_embeds"] is True and m["thresholds"]["recap_counts"] is True  # its messages as embeds, with the counts
    # And its players' client goes by its name and icon: the window, the zips, the apps and the files the proxy serves
    assert (config.get(c, "brand"), config.get(c, "brand_file")) == ("Example World", "example-world")
    assert config.get(c, "client_linux") == "true"
    assert config.get(c, "client_icon") == str(tmp_path / "icon.png") and "example-world-[0-9a-z-]+[.]zip" in config.caddyfile(c)
    # And its own pages and files take the place of the website's
    assert (config.web_config(c)["site_dir"], config.services_env(c)["SITE_DIR"]) == ("/site", "site")
    # And its own game dials: no strange box, no update chat line, shops at the item's value
    assert (world["strange_box"], world["update_chat_line"], world["shop_prices_from_value"]) == ("false", "false", "true")
    assert world["closed_economy_values"] == "true"
    assert (world["holiday_seasons"], world["holiday_zone"]) == ("true", '"America/New_York"') and config.wiki_args(c)["HOLIDAY_SEASONS"] == "1"
    assert world["dg_start_one_set"] == "true"
    assert world["player_reports"] == "true"
    assert world["staff_tools"] == "true"
    # And its owners and administrators sign in, and its staff portal answers, only from its own network
    assert world["owner_networks"] == '["192.168.20.0/26"]'
    assert "\t@staff_away {\n\t\tpath /admin /admin/* /api/admin /api/admin/*\n\t\tnot remote_ip 192.168.20.0/26\n\t}\n\thandle @staff_away {\n\t\trespond 404" in config.caddyfile(c)
    # And its world's network is on the subnet its host's rules name
    assert (config.env(c, "express")["WORLD_SUBNET"], config.env(c, "express")["WORLD_BRIDGE"]) == ("10.43.60.0/24", "br-academy-6")
    assert "subnet" not in world
    # And its clients trust its own builds
    assert config.get(c, "client_update_key") == "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8A"
    # And the site it configures says no word of AI play on any page it has, and has none of AI play's
    import sys
    sys.path.insert(0, str(ROOT / "web"))
    import serve
    from http.server import ThreadingHTTPServer
    import threading
    import urllib.error
    import urllib.request
    serve.Handler.site = serve.Site(web, fetch=lambda *a, **k: (503, {}))
    serve.Handler.sprites = serve.Handler.fonts = tmp_path
    httpd = ThreadingHTTPServer(("127.0.0.1", 0), serve.Handler)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()

    def ask(path: str) -> tuple[int, str]:
        try:
            with urllib.request.urlopen(f"http://127.0.0.1:{httpd.server_port}{path}", timeout=5) as r:
                return r.status, r.read().decode()
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode()
    try:
        for path in config.AI_PAGES + ["/rl", "/static/bot.py"]:
            assert ask(path)[0] == 404, path
        assert "drag <b>Example World</b> into Applications" in ask("/download")[1]  # its zips' app, by its name
        for path in serve.PAGES:
            if path in web["hide"]:
                continue
            status, body = ask(path)
            page = re.sub(r"<script\b.*?</script>", "", body, flags=re.S)
            # what a visitor reads: the text, and the hover titles and alt texts (not ids and classes)
            text = re.sub(r"<[^>]*>", " ", page) + " ".join(re.findall(r'(?:title|alt|placeholder|aria-label)="([^"]*)"', page))
            assert status == 200 and not AI_WORDS.findall(text), (path, AI_WORDS.findall(text))
            assert " - Example World</title>" in body and ">Example World</a>" in body and 'data-ai=""' in body, path
            assert not re.search(r'href="(/connect|/bench|/rl)"', body), path
    finally:
        httpd.shutdown()
    # And our own worlds' config keeps AI play on, its pages and routes as they are
    ours = conf(tmp_path, (ROOT / "config.ai-on.example.yaml").read_text())
    assert config.ai_play(ours) and config.public_paths(ours) == config.PUBLIC_PATHS and config.web_config(ours)["hide"] == []
    assert "ai_play" not in keys(config.render(ours, "express")) and config.web_config(ours)["name"] == "OSRS Academy"
    assert (config.client(ours, "express")["ai_play"], config.client(ours, "express")["brand"]) == (True, "")
    assert not {"AI_PLAY", "HOLIDAY_SEASONS", "SITE_NAME", "ONE_WORLD"} & set(config.wiki_args(ours))
    assert (config.get(ours, "host_cron"), config.get(ours, "game_feed_worlds")) == ("", "")
    assert config.get(ours, "client_update_key") == ""  # the committed academy-update-key.txt
    assert "WORLD_SUBNET" not in config.env(ours, "express")
    assert (config.get(ours, "brand"), config.get(ours, "brand_file"), config.get(ours, "client_icon"), config.get(ours, "client_linux")) == ("OSRS Academy", "osrs-academy", "", "")
    assert config.files(ours) == config.FILES
    assert "site_dir" not in config.web_config(ours) and "SITE_DIR" not in config.services_env(ours)
    assert not {"strange_box", "update_chat_line", "shop_prices_from_value", "closed_economy_values", "dg_start_one_set", "player_reports", "staff_tools"} & set(keys(config.render(ours, "express")))
    assert keys(config.render(ours, "express"))["holiday_seasons"] == "false"
    assert "owner_networks" not in keys(config.render(ours, "express")) and "@staff_away" not in config.caddyfile({**ours, "domain": "example.org"})


def test_a_world_with_a_subnet_pins_its_network_to_it():
    pinned = yaml.safe_load((ROOT / "deploy/docker/world.subnet.yml").read_text())["networks"]["default"]
    assert pinned["driver_opts"]["com.docker.network.bridge.name"] == "${WORLD_BRIDGE}" and pinned["ipam"]["config"] == [{"subnet": "${WORLD_SUBNET}"}]
    stack = (ROOT / "deploy/stack.sh").read_text()
    assert "$b/deploy/docker/world.subnet.yml" in stack and 'WORLD_SUBNET=* ]]; then envs="$envs:world.subnet.yml"' in stack


def test_the_public_services_and_the_worlds_run_without_capabilities():
    services = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())["services"]
    for name in ("wiki", "web", "tls", "rlseats", "rlfight", "rlarena"):
        s = services[name]
        assert (s["cap_drop"], s["security_opt"]) == (["ALL"], ["no-new-privileges:true"]), name
    assert services["tls"]["cap_add"] == ["NET_BIND_SERVICE"]  # 80 and 443, nothing else
    assert "cap_drop" not in services["ladderbots"] and services["ladderbots"]["cap_add"] == ["SYS_ADMIN"]  # its own sandbox
    world = yaml.safe_load((ROOT / "deploy/docker/world.yml").read_text())["services"]
    for name in ("net", "server"):
        assert (world[name]["cap_drop"], world[name]["security_opt"]) == (["ALL"], ["no-new-privileges:true"]), name
    assert world["db"]["security_opt"] == ["no-new-privileges:true"] and "cap_drop" not in world["db"]


def test_the_hardening_switches_are_off_unless_set_and_the_no_ai_example_sets_them(tmp_path):
    # Given a config that names none of them
    c = conf(tmp_path, "worlds:\n  express: {id: 6}\ndomain: example.org\n")
    # Then the host agent runs, the viewer as before, the secrets' copy stays, the backup is at 04:30, Caddy names itself
    assert [config.get(c, k) for k in ("host_agent", "viewer_unprivileged", "services_env_copy", "backup_cron")] == ["true", "", "true", "30 4"]
    assert "header -Server" not in config.caddyfile(c)
    # Given the no-AI example
    c = conf(tmp_path, no_ai_sample())
    assert [config.get(c, k) for k in ("host_agent", "viewer_unprivileged", "services_env_copy", "backup_cron")] == ["", "true", "", "30 4"]
    # Then every site the proxy answers drops the Server header
    sites = re.findall(r"(?m)^([^\s{#][^\n]*) \{\n\theader -Server\n", config.caddyfile(c))
    assert len(sites) == len(re.findall(r"(?m)^[^\s{#][^\n]* \{\n", config.caddyfile(c))) and sites
    # And a backup time that is not a time is refused
    with pytest.raises(SystemExit, match="backup_at"):
        config.backup_cron({"backup_at": "25:00"})
    assert config.backup_cron({"backup_at": "01:45"}) == "45 1"


def test_without_the_host_agent_the_website_keeps_every_other_volume():
    # services.no-hostagent.yml replaces web's volumes whole: they are services.yml's less the host agent's folder
    base = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())["services"]["web"]["volumes"]
    text = (ROOT / "deploy/docker/services.no-hostagent.yml").read_text().replace("!override", "").replace("!reset", "")
    off = yaml.safe_load(text)["services"]["web"]
    assert off["volumes"] == [v for v in base if ":/hostagent" not in v]
    assert off["group_add"] == [] and off["environment"] == {"HOSTAGENT_TOKEN": ""}
    viewer = yaml.safe_load((ROOT / "deploy/docker/services.viewer.yml").read_text())["services"]["viewer"]
    assert viewer["cap_drop"] == ["ALL"] and viewer["user"].startswith("${HOST_UID")
    stack = (ROOT / "deploy/stack.sh").read_text()
    assert 'dc="$dc -f deploy/docker/services.no-hostagent.yml"' in stack and 'dc="$dc -f deploy/docker/services.viewer.yml"' in stack


def test_the_browser_client_is_served_only_where_web_play_is_on(tmp_path):
    text = ("host: rs\naddress: play.example.org\ndomain: example.org\nweb: {%s}\nworlds:\n"
            "  express: {id: 6}\n  normal: {id: 5}\n  dev: {id: 7, bind: 127.0.0.1}\n")
    # Given a public host without web.play, Then no world listens for a browser and the proxy passes none on
    off = conf(tmp_path, text % "")
    assert "WEB_PLAY" not in config.env(off, "express") and "websocket_enabled = false" in config.render(off, "express")
    assert "/wire" not in config.caddyfile(off) and "/srv/play" not in config.caddyfile(off)
    # When it is on, Then the players' worlds listen, for the client's page alone; the world on loopback does not
    on = conf(tmp_path, text % "play: true")
    assert config.env(on, "express")["WEB_PLAY"] == "1" and "WEB_PLAY" not in config.env(on, "dev")
    conf_ = config.render(on, "normal")
    assert "websocket_enabled = true" in conf_ and "websocket_enabled = false" in config.render(on, "dev")
    assert 'websocket_origins = "https://play.example.org"' in conf_
    server = conf_.split("[server]")[1]
    assert "websocket_origins" in server.split("\n[")[0]
    # and the proxy serves the page, each world's /wire to its own listener, and answers the page's questions of a world
    sites = config.caddyfile(on)
    assert sites.count("handle @play {") == 1 and sites.count("handle /wire {") == 2
    first = sites.split("w6.play.example.org, play.example.org {")[1].split("w5.play.example.org {")[0]
    assert "\t\thost play.example.org\n" in first and "handle @play {" in first and "/mcp" in first  # not on the website; the world's own routes stay
    # the page may ask its worlds and the wiki (the drop tables), and nobody else
    assert "connect-src 'self' https://*.play.example.org wss://*.play.example.org https://wiki.example.org;" in first
    w5 = sites.split("w5.play.example.org {")[1]
    # (a game connection outlives every reload of the proxy: without the delay each one ends them all)
    assert "reverse_proxy 127.0.0.1:53599 {\n\t\t\tstream_close_delay 30d\n" in w5 and "header Origin https://play.example.org\n" in w5 and "PUT" in w5
    assert "respond @operator 403" in w5 and "X-Academy-Token" not in w5.split("Access-Control-Allow-Headers")[1].split("\n")[0]
    # and the website links it, and has no word of it where it is off
    assert (config.web_config(on)["links"]["play"], config.web_config(off)["links"]["play"]) == ("https://play.example.org/", "")
    # and the client it configures dials each world's own name
    assert config.web_client(on)["wire"] == "wss://w{world}.play.example.org/wire" and config.web_client(on)["world"] == 6
