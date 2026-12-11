package content.quest.thefeud

import core.api.sendMessage
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption

/*
 * GENERATED from archive/online/osrs/transcripts-quests/Transcript_The Feud.wikitext: every line, option and branch of
 * the transcript word for word. Do not edit by hand; what the lines do (items, stages, fights) lives in FeudHooks.
 * Entry labels are the section ids ("s3" is the transcript's third heading); [FeudHooks] chooses one per talk.
 */
class FeudChat(private val entry: String, private val h: FeudHooks = FeudHooks) : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ -> loadLabel(p, entry) }
        s0()
        s2()
        s3()
        s4()
        s5()
        s6()
        s7()
        s9()
        s10()
        s11()
        s12()
        s13()
        s14()
        s15()
        s16()
        s18()
        s19()
        s21()
        s23()
        s24()
        s25()
        s27()
        s28()
        s29()
        s30()
        s31()
        s33()
        s34()
        s35()
        s36()
        s38()
        s39()
        s40()
        s43()
        s44()
        s45()
        s46()
        s47()
        s48()
        s50()
        s52()
        s53()
        s55()
        s56()
        s57()
        s58()
        s59()
        s60()
        s62()
        s63()
        s65()
        s66()
        s67()
        s69()
        s70()
        s71()
        s72()
        s73()
        s74()
        s75()
        s76()
        s78()
        s79()
        s80()
        s82()
        s83()
        s85()
        s86()
        s87()
        s88()
        s89()
        s91()
        s92()
        s93()
        s94()
        s95()
        s96()
        s97()
        s99()
        s100()
        s101()
        s102()
        s104()
        s105()
        s106()
        s107()
        s108()
        s110()
        s111()
        s112()
        s113()
        s114()
        s116()
        s118()
        s119()
        s121()
        s122()
        s124()
        s125()
        s127()
        s128()
        s129()
        s130()
        s132()
        label("END")
    }

    /** Getting started (transcript line 6) */
    private fun s0() {
        label("s0")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Good day and welcome back to Al Kharid.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "My name is Ali Morrisane - the greatest salesman in the world.")
        goto("s0_menu1")
        label("s0_menu1")
        options(DialogueOption("s0_o2", "Are you really the greatest salesman in the world?", skipPlayer = true) { p, n -> h.show(p, n, "s0.o10") }, DialogueOption("s0_o20", "So what are you selling then?", skipPlayer = true) { p, n -> h.show(p, n, "s0.o52") }, title = "Select an Option")
        label("s0_o2")
        exec { p, n -> h.picked(p, n, "s0.o10") }
        player(ChatAnim.HALF_ASKING, "If you're the greatest salesman in the world, why are you still selling goods from a stall?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Well one can only do and sell so much. If I had more staff I'd be able to sell more, rather than wasting my time on menial things. I could get on with selling sand to the Bedabin and useless tourist trinkets to just about")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "everyone else.")
        goto("s0_menu3")
        label("s0_menu3")
        options(DialogueOption("s0_o4", "I'm too busy to help. Adventuring is a full time job you know!", skipPlayer = true) { p, n -> h.show(p, n, "s0.o15") }, DialogueOption("s0_o8", "I'd like to help you, but...", skipPlayer = true) { p, n -> h.show(p, n, "s0.o24") }, title = "Select an Option")
        label("s0_o4")
        exec { p, n -> h.picked(p, n, "s0.o15") }
        player(ChatAnim.NEUTRAL, "I'm too busy to help. Adventuring is a full time job you know!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "No problem my friend, perhaps another time.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Anyway, have a look at my wares.")
        goto("s0_menu5")
        label("s0_menu5")
        options(DialogueOption("s0_o6", "No, I'm really too busy.", skipPlayer = true) { p, n -> h.show(p, n, "s0.o20") }, DialogueOption("s0_o7", "Okay.", skipPlayer = true) { p, n -> h.show(p, n, "s0.o22") }, title = "Select an Option")
        label("s0_o6")
        exec { p, n -> h.picked(p, n, "s0.o20") }
        goto("END")
        label("s0_o7")
        exec { p, n -> h.picked(p, n, "s0.o22") }
        exec { p, n -> h.act(p, n, "s0.a23") }
        goto("END")
        label("s0_o8")
        exec { p, n -> h.picked(p, n, "s0.o24") }
        player(ChatAnim.NEUTRAL, "I'd like to help you but...")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Yes, I know, I know - the life of a shop keeper isn't slaying dragons and wooing damsels, but it has its charms.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Although perhaps you can help me some other way. A nephew of mine lives not too far from here in a little town called Pollnivneach. He was supposed to become my assistant, but he hasn't shown up. If you fetch him")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "here I'll give you the first month of his salary!")
        exec { p, n -> when { h.cond(p, n, "s0.c29") -> loadLabel(p, "s0_c10"); else -> loadLabel(p, "s0_after9") } } // no condition met: on to the rest (the label below is a stage of its own)
        label("s0_c10")
        exec { p, n -> h.act(p, n, "s0.b30") }
        line("Before starting this quest, be aware that your combat level is lower than the recommended level of 40.")
        goto("s0_after9")
        label("s0_after9")
        goto("s0_menu11")
        label("s0_menu11")
        options(DialogueOption("s0_o12", "Yes.", skipPlayer = true) { p, n -> h.show(p, n, "s0.o32") }, DialogueOption("s0_o16", "No.", skipPlayer = true) { p, n -> h.show(p, n, "s0.o43") }, title = "Start The Feud quest?")
        label("s0_o12")
        exec { p, n -> h.picked(p, n, "s0.o32") }
        player(ChatAnim.NEUTRAL, "I'll find your nephew.")
        player(ChatAnim.NEUTRAL, "But you had better become the greatest merchant in Gielinor once I succeed!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Ah, many thanks, my friend. My nephew's name is Ali and he lives to the south in a town called Pollnivneach.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Tell him his uncle Ali M needs his help up in Al Kharid.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "And while you're here, have a look at my wares.")
        goto("s0_menu13")
        label("s0_menu13")
        options(DialogueOption("s0_o14", "No, I'm really too busy.", skipPlayer = true) { p, n -> h.show(p, n, "s0.o39") }, DialogueOption("s0_o15", "Okay.", skipPlayer = true) { p, n -> h.show(p, n, "s0.o41") }, title = "Select an Option")
        label("s0_o14")
        exec { p, n -> h.picked(p, n, "s0.o39") }
        goto("END")
        label("s0_o15")
        exec { p, n -> h.picked(p, n, "s0.o41") }
        exec { p, n -> h.act(p, n, "s0.a42") }
        goto("END")
        label("s0_o16")
        exec { p, n -> h.picked(p, n, "s0.o43") }
        player(ChatAnim.NEUTRAL, "I'm too busy to help. Adventuring is a full time job you know!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "No problem my friend, perhaps another time.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Anyway, have a look at my wares.")
        goto("s0_menu17")
        label("s0_menu17")
        options(DialogueOption("s0_o18", "No, I'm really too busy.", skipPlayer = true) { p, n -> h.show(p, n, "s0.o48") }, DialogueOption("s0_o19", "Okay.", skipPlayer = true) { p, n -> h.show(p, n, "s0.o50") }, title = "Select an Option")
        label("s0_o18")
        exec { p, n -> h.picked(p, n, "s0.o48") }
        goto("END")
        label("s0_o19")
        exec { p, n -> h.picked(p, n, "s0.o50") }
        exec { p, n -> h.act(p, n, "s0.a51") }
        goto("END")
        label("s0_o20")
        exec { p, n -> h.picked(p, n, "s0.o52") }
        exec { p, n -> h.act(p, n, "s0.a53") }
        goto("END")
    }

    /** Asking the locals / Talking to Ali Morrisane before any other progress (transcript line 56) */
    private fun s2() {
        label("s2")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali Morrisane"), "I sent you to learn the whereabouts of my nephew, Ali. Is there any word of him in Pollnivneach?")
        player(ChatAnim.NEUTRAL, "Not yet, I'm afraid.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "That's not really the news I was hoping for.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali Morrisane"), "But since you've been gone trade has gotten even busier. Will you have a look at my wares?")
        goto("s2_menu1")
        label("s2_menu1")
        options(DialogueOption("s2_o2", "No, I'm really too busy.", skipPlayer = true) { p, n -> h.show(p, n, "s2.o62") }, DialogueOption("s2_o3", "Okay.", skipPlayer = true) { p, n -> h.show(p, n, "s2.o64") }, title = "Select an Option")
        label("s2_o2")
        exec { p, n -> h.picked(p, n, "s2.o62") }
        goto("END")
        label("s2_o3")
        exec { p, n -> h.picked(p, n, "s2.o64") }
        exec { p, n -> h.act(p, n, "s2.a65") }
        goto("END")
    }

    /** Asking the locals / Talking to Ali the Mayor (transcript line 67) */
    private fun s3() {
        label("s3")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Welcome, adventurer, to the town of Pollnivneach, the gateway to Menaphos and Al Kharid. My name is Ali and I'm the mayor of this town. I hope you enjoy your stay here.")
        player(ChatAnim.NEUTRAL, "Thank you. That is one of the warmest welcomes I've ever had! People generally treat travelling adventurers with suspicion.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "All are welcome here. Now more than ever I suppose.")
        player(ChatAnim.HALF_ASKING, "What do you mean by that?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "There's trouble in town, and a lot of villagers have left as a result. Things are looking dire.")
        player(ChatAnim.NEUTRAL, "I'm looking for someone called Ali.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Well, take your pick!")
        player(ChatAnim.NEUTRAL, "I mean I'm looking for a specific Ali. He's Ali Morrisane's nephew.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Oh, that Ali! Well, er, your best bet is to ask around town. I'm sure someone will know what he's up to.")
        goto("END")
    }

    /** Asking the locals / Talking to Ali the Camel Man (transcript line 79) */
    private fun s4() {
        label("s4")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Welcome to my discount camel store. Can I help you with anything?")
        goto("s4_menu1")
        label("s4_menu1")
        options(DialogueOption("s4_o2", "A discount camel store?", skipPlayer = true) { p, n -> h.show(p, n, "s4.o82") }, DialogueOption("s4_o12", "Tell me about this town.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o119") }, DialogueOption("s4_o20", "Lovely day isn't it?", skipPlayer = true) { p, n -> h.show(p, n, "s4.o159") }, DialogueOption("s4_o21", "Are those camels around the side for sale?", skipPlayer = true) { p, n -> h.show(p, n, "s4.o166") }, DialogueOption("s4_o25", "I'm looking for Ali from Pollnivneach.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o177") }, title = "Select an Option")
        label("s4_o2")
        exec { p, n -> h.picked(p, n, "s4.o82") }
        player(ChatAnim.HALF_ASKING, "A discount camel store?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Yes - it's my great idea - selling camels at discounted prices so that the common man can experience the joys of owning a camel of their very own! They're not just a source of kebab meat you know!")
        goto("s4_menu3")
        label("s4_menu3")
        options(DialogueOption("s4_o4", "So can I buy a camel then? I'm hungry!", skipPlayer = true) { p, n -> h.show(p, n, "s4.o86") }, DialogueOption("s4_o5", "Yes, camels are beautiful creatures.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o90") }, DialogueOption("s4_o9", "Why would I want a camel? All they do is spit and...", skipPlayer = true) { p, n -> h.show(p, n, "s4.o101") }, DialogueOption("s4_o10", "Actually, I think I was a camel in a previous life.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o106") }, DialogueOption("s4_o11", "So is the discount camel business good then?", skipPlayer = true) { p, n -> h.show(p, n, "s4.o112") }, title = "Select an Option")
        label("s4_o4")
        exec { p, n -> h.picked(p, n, "s4.o86") }
        player(ChatAnim.NEUTRAL, "So can I buy a camel then? I'm hungry!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "I would never sell one to the likes of you! They are beautiful, majestic creatures, not food! Get out of my shop.")
        goto("END")
        label("s4_o5")
        exec { p, n -> h.picked(p, n, "s4.o90") }
        player(ChatAnim.NEUTRAL, "Yes, camels are beautiful creatures.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Ah, wondrous camels! Best of all Saradomin's creations. Ships of the desert, far more useful than any horse or donkey. Truly, they are a man's best friend.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Perhaps you'd like a camel of your own? You're in the right place, if so...")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_menu6")
        options(DialogueOption("s4_o7", "Well yes, actually I would like to ask about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o96") }, DialogueOption("s4_o8", "No, but thanks for your time.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o98") }, title = "Select an Option")
        label("s4_o7")
        exec { p, n -> h.picked(p, n, "s4.o96") }
        goto("s4_menu1")
        label("s4_o8")
        exec { p, n -> h.picked(p, n, "s4.o98") }
        player(ChatAnim.NEUTRAL, "No, but thanks for your time.")
        goto("END")
        label("s4_o9")
        exec { p, n -> h.picked(p, n, "s4.o101") }
        player(ChatAnim.NEUTRAL, "Why would I want a camel? All they do is spit and...")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Pah! I've seen mummies with more brains than you! If you treat camels badly then of course they're going to spit at you. May your robes never be clean again!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_o10")
        exec { p, n -> h.picked(p, n, "s4.o106") }
        player(ChatAnim.NEUTRAL, "Actually, I think I was a camel in a previous life.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "You're teasing me now! You rogue!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Everyone laughs at the poor Discount Camel Seller.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_o11")
        exec { p, n -> h.picked(p, n, "s4.o112") }
        player(ChatAnim.HALF_ASKING, "So is the discount camel business good then?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Business is booming! Pollnivneach has never seen this number of visitors.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "In fact I'm thinking of expanding and trying to break into the camel hire market.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "If only I could figure out how to get people to return the camels...")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_o12")
        exec { p, n -> h.picked(p, n, "s4.o119") }
        player(ChatAnim.NEUTRAL, "Tell me about this town.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Well, Pollnivneach is a funny little place. It's a small town and you'd think it'd be nice and quiet.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "But those Menaphites and bandits are making the place quite unbearable.")
        goto("s4_menu13")
        label("s4_menu13")
        options(DialogueOption("s4_o14", "In what way?", skipPlayer = true) { p, n -> h.show(p, n, "s4.o124") }, DialogueOption("s4_o15", "Well the weak will always be trodden on. Why not stand up to them?", skipPlayer = true) { p, n -> h.show(p, n, "s4.o133") }, DialogueOption("s4_o16", "Perhaps I could help.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o139") }, title = "Select an Option")
        label("s4_o14")
        exec { p, n -> h.picked(p, n, "s4.o124") }
        player(ChatAnim.HALF_ASKING, "In what way?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Well, one group is as bad as the other! They steal, they fight, they cause trouble with us locals. Just yesterday one of those bandits came looking for protection money!")
        player(ChatAnim.HALF_ASKING, "Why don't the authorities stop this?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "We're a small town. We don't have the resources to keep the gangs off our backs! Menaphos and Al Kharid are no help either.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "To tell the truth we live in hope that an outsider, someone with no ties to either group, could broker a deal to halt the hostilities between them.")
        player(ChatAnim.NEUTRAL, "Hmm...")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_o15")
        exec { p, n -> h.picked(p, n, "s4.o133") }
        player(ChatAnim.HALF_ASKING, "Well the weak will always be trodden on. Why not stand up to them?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "That's a little unfair, my friend. We can't all be brave adventurers. If we were, where would you purchase quality camels at discounted prices?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "You might think about that. Anyway, isn't it the job of the brave adventurer to protect the weak and innocent from evil and harm?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_o16")
        exec { p, n -> h.picked(p, n, "s4.o139") }
        player(ChatAnim.NEUTRAL, "Perhaps I could help.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Yes, perhaps you could.")
        player(ChatAnim.HALF_ASKING, "You know the politics better than I do. What do you recommend?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Me?! I am but a humble discount camel seller. You're the adventurer, don't you know what to do?")
        goto("s4_menu17")
        label("s4_menu17")
        options(DialogueOption("s4_o18", "Of course I know what to do! I was just testing you!", skipPlayer = true) { p, n -> h.show(p, n, "s4.o145") }, DialogueOption("s4_o19", "Perhaps I should know, but offered advice should never be shunned.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o151") }, title = "Select an Option")
        label("s4_o18")
        exec { p, n -> h.picked(p, n, "s4.o145") }
        player(ChatAnim.NEUTRAL, "Of course I know what to do! I was just testing you!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "That is reassuring to hear. Too often one meets brainless adventurers whose solution to every problem is to hack, maim and murder.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "I'm glad to know you're not of that ilk.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_o19")
        exec { p, n -> h.picked(p, n, "s4.o151") }
        player(ChatAnim.NEUTRAL, "Perhaps I should know, but offered advice should never be shunned.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "The state of adventurers today. They need everything spelled out for them.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "What, you want me to put a little note in your quest journal?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "But fine, I'll give you a hint. Try and see if you can get the gangs to agree to a truce by offering them each a token gift as an act of reconciliation.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "If that fails to work, you must consider trying to influence the gangs from within.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_o20")
        exec { p, n -> h.picked(p, n, "s4.o159") }
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "It's a beautiful day today, but word has it that it will rain tomorrow.")
        player(ChatAnim.HALF_ASKING, "Really?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "No! When have you ever known it to rain here in Gielinor?")
        player(ChatAnim.NEUTRAL, "Oh. Anyway...")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s4_o21")
        exec { p, n -> h.picked(p, n, "s4.o166") }
        player(ChatAnim.HALF_ASKING, "Are those camels around the side for sale?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Those two camels around the side are already sold.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "I've got new stock coming very soon though. Come back later if you're still interested.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu22")
        label("s4_menu22")
        options(DialogueOption("s4_o23", "Well yes, actually I would like to ask about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o172") }, DialogueOption("s4_o24", "No, but thanks for your time.", skipPlayer = true) { p, n -> h.show(p, n, "s4.o174") }, title = "Select an Option")
        label("s4_o23")
        exec { p, n -> h.picked(p, n, "s4.o172") }
        goto("s4_menu1")
        label("s4_o24")
        exec { p, n -> h.picked(p, n, "s4.o174") }
        player(ChatAnim.NEUTRAL, "No, but thanks for your time.")
        goto("END")
        label("s4_o25")
        exec { p, n -> h.picked(p, n, "s4.o177") }
        player(ChatAnim.NEUTRAL, "I'm looking for Ali from Pollnivneach.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Well, you've found your man.")
        player(ChatAnim.HALF_ASKING, "Really? Do you have an uncle called Ali?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Why yes - all my uncles are called Ali!")
        player(ChatAnim.HALF_ASKING, "Oh dear! Do any of them own a stall in the Al Kharid Bazaar?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Well no, but one of them owns a moderately successful camel hire franchise.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Have you considered hiring a camel? Or perhaps purchasing one of your own? I can get you a discount.")
        player(ChatAnim.NEUTRAL, "Never mind.")
        goto("END")
    }

    /** Asking the locals / Talking to the Rug Merchant (transcript line 188) */
    private fun s5() {
        label("s5")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Rug Merchant"), "Greetings, desert traveller. Do you require the services of Ali Morrisane's flying carpet fleet?")
        goto("s5_menu1")
        label("s5_menu1")
        options(DialogueOption("s5_o2", "Yes please.", skipPlayer = true), DialogueOption("s5_o3", "Tell me about Ali Morrisane.", skipPlayer = true) { p, n -> h.show(p, n, "s5.o193") }, DialogueOption("s5_o4", "Tell me about this magic carpet fleet.", skipPlayer = true), DialogueOption("s5_o5", "I have some questions.", skipPlayer = true), DialogueOption("s5_o6", "No thanks.", skipPlayer = true), title = "Select an option")
        label("s5_o2")
        exec { p, n -> h.act(p, n, "s5.q192") }
        goto("END")
        label("s5_o3")
        exec { p, n -> h.picked(p, n, "s5.o193") }
        player(ChatAnim.NEUTRAL, "Tell me about Ali Morrisane.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Rug Merchant"), "What, you haven't heard of Ali M? Possibly the greatest salesman of the Kharidian empire if not all Gielinor?")
        player(ChatAnim.NEUTRAL, "Hold on... yes I can place him now. He has me looking for his nephew Ali, I think he needs some help with his shop.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Rug Merchant"), "I wouldn't be surprised, he's mentioned to me on a few occasions that he is thinking of diversifying even further.")
        player(ChatAnim.HALF_ASKING, "You wouldn't have seen his nephew about then?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Rug Merchant"), "No it's been a quite a while since I last saw him.")
        goto("s5_menu1")
        label("s5_o4")
        exec { p, n -> h.act(p, n, "s5.q201") }
        goto("END")
        label("s5_o5")
        exec { p, n -> h.act(p, n, "s5.q202") }
        goto("END")
        label("s5_o6")
        exec { p, n -> h.act(p, n, "s5.q203") }
        goto("END")
    }

    /** Asking the locals / Talking to a Street urchin (transcript line 205) */
    private fun s6() {
        label("s6")
        player(ChatAnim.NEUTRAL, "Hello there!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "What do you want? Information?")
        player(ChatAnim.HALF_ASKING, "What would you know?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "No one knows what's going on in the streets better than me. I live, sleep, eat and drink here. The fact that I'm so small means that people tend to ignore me which helps even more.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
        label("s6_menu1")
        options(DialogueOption("s6_o2", "Yes tell me about...", skipPlayer = true) { p, n -> h.show(p, n, "s6.o212") }, DialogueOption("s6_o9", "No thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s6.o245") }, title = "Select an Option")
        label("s6_o2")
        exec { p, n -> h.picked(p, n, "s6.o212") }
        player(ChatAnim.NEUTRAL, "Yes, tell me about...")
        goto("s6_menu3")
        label("s6_menu3")
        options(DialogueOption("s6_o4", "The Menaphites", skipPlayer = true) { p, n -> h.show(p, n, "s6.o215") }, DialogueOption("s6_o5", "The bandits", skipPlayer = true) { p, n -> h.show(p, n, "s6.o221") }, DialogueOption("s6_o6", "The Mayor", skipPlayer = true) { p, n -> h.show(p, n, "s6.o226") }, DialogueOption("s6_o7", "Ali Morrisane's nephew", skipPlayer = true) { p, n -> h.show(p, n, "s6.o232") }, DialogueOption("s6_o8", "The town", skipPlayer = true) { p, n -> h.show(p, n, "s6.o240") }, title = "Select an Option")
        label("s6_o4")
        exec { p, n -> h.picked(p, n, "s6.o215") }
        player(ChatAnim.NEUTRAL, "Tell me about the Menaphites.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "They're a bad bunch, always starting fights down in the Asp and Snake. Word on the street is that they're led by some deranged priest. Nobody's ever seen them though - they do all their deals through Ali 'the")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Operator'. I reckon they're up to something, but they're such a close knit group that little ever slips out.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
        label("s6_o5")
        exec { p, n -> h.picked(p, n, "s6.o221") }
        player(ChatAnim.NEUTRAL, "Tell me about the bandits.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "There's not much to say, really. They're just a group of local thugs led by the biggest and strongest amongst them. If they have any other plans, I don't know about it.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
        label("s6_o6")
        exec { p, n -> h.picked(p, n, "s6.o226") }
        player(ChatAnim.NEUTRAL, "Tell me about the Mayor.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "The mayor is a spineless coward! He never stands up to anybody. That's why the Menaphites are so strong now! He let them stay, and then they started causing trouble. When he realised his mistake, he hired a band")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "of local thugs to drive them out, but they saw how weak he was and turned on us too. Now we've got bandits and Menaphites, and the mayor isn't doing anything!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
        label("s6_o7")
        exec { p, n -> h.picked(p, n, "s6.o232") }
        player(ChatAnim.NEUTRAL, "Tell me about Ali Morrisane's nephew.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "I know him! He used to kick us when he caught any of us stealing from his stall.")
        player(ChatAnim.HALF_ASKING, "Do you know where he is now then?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "He disappeared a little while ago. All I know is it had something to do with the gangs. Probably he scammed them. You'd have to gain their trust to find out more, m'afraid - if I get too close, they might disappear me")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "too!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
        label("s6_o8")
        exec { p, n -> h.picked(p, n, "s6.o240") }
        player(ChatAnim.NEUTRAL, "Tell me about the town.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "It's boring! We're not as big as Menaphos or as powerful as Al Kharid, and we've got a really nasty crime problem. It's no wonder so many grown-ups have left.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
        label("s6_o9")
        exec { p, n -> h.picked(p, n, "s6.o245") }
        player(ChatAnim.NEUTRAL, "No thanks.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Come back if you need any info about anything in the town.")
        player(ChatAnim.NEUTRAL, "I will do thanks.")
        goto("END")
    }

    /** Asking the locals / Talking to the Ali the Barman (transcript line 251) */
    private fun s7() {
        label("s7")
        player(ChatAnim.NEUTRAL, "Hello there.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Good day. Can I help you with anything?")
        goto("s7_menu1")
        label("s7_menu1")
        options(DialogueOption("s7_o2", "Yes, I'd like a drink please.", skipPlayer = true) { p, n -> h.show(p, n, "s7.o255") }, DialogueOption("s7_o3", "What's going on in town?", skipPlayer = true) { p, n -> h.show(p, n, "s7.o258") }, DialogueOption("s7_o7", "I'm looking for Ali from Pollnivneach.", skipPlayer = true) { p, n -> h.show(p, n, "s7.o270") }, DialogueOption("s7_o8", "The 'Asp and Snake'? What a strange name for a bar.", skipPlayer = true) { p, n -> h.show(p, n, "s7.o281") }, title = "Select an Option")
        label("s7_o2")
        exec { p, n -> h.picked(p, n, "s7.o255") }
        player(ChatAnim.NEUTRAL, "Yes, I'd like a drink please.")
        exec { p, n -> h.act(p, n, "s7.a257") }
        goto("END")
        label("s7_o3")
        exec { p, n -> h.picked(p, n, "s7.o258") }
        player(ChatAnim.HALF_ASKING, "What's going on in town?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Nothing much really. About what you'd expect from a sleepy little town like ours.")
        player(ChatAnim.NEUTRAL, "What about those two gangs? That seems exciting.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "They're paying customers, so I won't rock the boat if you don't mind.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Is there anything else I can help you with?")
        goto("s7_menu4")
        label("s7_menu4")
        options(DialogueOption("s7_o5", "No thanks, I'm ok.", skipPlayer = true) { p, n -> h.show(p, n, "s7.o265") }, DialogueOption("s7_o6", "Yes, I'd like to talk about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s7.o268") }, title = "Select an Option")
        label("s7_o5")
        exec { p, n -> h.picked(p, n, "s7.o265") }
        player(ChatAnim.NEUTRAL, "No thanks, I'm ok. Thanks for your time.")
        goto("END")
        label("s7_o6")
        exec { p, n -> h.picked(p, n, "s7.o268") }
        goto("s7_menu4")
        label("s7_o7")
        exec { p, n -> h.picked(p, n, "s7.o270") }
        player(ChatAnim.NEUTRAL, "I'm looking for Ali from Pollnivneach.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Well, I'm called Ali and I'm from here. Are you looking for me?")
        player(ChatAnim.HALF_ASKING, "Do you have an uncle called Ali?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Yes! All my uncles are called Ali!")
        player(ChatAnim.HALF_ASKING, "Oh dear. Well do any of your uncles have a stall in the Bazaar in Al Kharid?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Um... no.")
        player(ChatAnim.HALF_ASKING, "Well do you know if anyone here does?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "That's a difficult question to answer. I don't know anyone else's uncles.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s7_o8")
        exec { p, n -> h.picked(p, n, "s7.o281") }
        player(ChatAnim.NEUTRAL, "The 'Asp and Snake'? What a strange name for a bar.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Maybe around these parts. Were you expecting it to have 'Ali' in the name?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "I did think about calling it 'Ali's', but then it'd get confused with the Camel Shop, the Kebab House, the Mayor's residence...")
        player(ChatAnim.NEUTRAL, "Yes, I get your point. It's a perfectly fine name.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Is there anything else I can help you with?")
        goto("s4_menu6")
    }

    /** Asking the locals / Talking to Drunken Ali / Initial dialogue (transcript line 290) */
    private fun s9() {
        label("s9")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Ahh, a kind stranger. Get this old man a drink so that he may wet his throat and tell you of the strange happenings in this town.")
        goto("END")
    }

    /** Asking the locals / Talking to Drunken Ali / Using the first beer on him (transcript line 294) */
    private fun s10() {
        label("s10")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Now where were we? Ah yes, Ali Morrisane's wayward nephew.")
        player(ChatAnim.HALF_ASKING, "What?! How did you know that's who I was looking for?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Er... well, he's a real scamp, that lad! I can't imagine a stranger would be asking after anyone else.")
        player(ChatAnim.HALF_ASKING, "Hmm. Well go on then, where is he?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "I'd tell you more, but my throat is drying up. This desert climate is an inhospitable one. Get me another beer so that I can continue my tale.")
        goto("END")
    }

    /** Asking the locals / Talking to Drunken Ali / After the first beer (transcript line 305) */
    private fun s11() {
        label("s11")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Get this poor, thirsty old man another drink so that he may wet his lips and continue.")
        goto("END")
    }

    /** Asking the locals / Talking to Drunken Ali / Using the second beer on him (transcript line 309) */
    private fun s12() {
        label("s12")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Drunken Ali"), "You are too kind, now what were we talking about?")
        player(ChatAnim.NEUTRAL, "Ali Morrisane's nephew.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Of course! I've known him since he was a wee lad. A right little mischievous beggar...")
        player(ChatAnim.HALF_ASKING, "Yes, I can imagine. Do you have any more recent information about him? Where is he?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Well now, if you had just asked me that in the first place I would have told you directly!")
        player(ChatAnim.HALF_ASKING, "You're right, I'm sorry for beating around the bush. Do you know where Ali's nephew is now, though?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "I'd tell you more, but my throat is drying up. This desert climate is an inhospitable one. Get me another beer so that I can continue my tale.")
        goto("END")
    }

    /** Asking the locals / Talking to Drunken Ali / After the second beer (transcript line 322) */
    private fun s13() {
        label("s13")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Drunken Ali"), "Alas, my throat has dried up, and I cannot speak... perhaps another drink would help?")
        goto("END")
    }

    /** Asking the locals / Talking to Drunken Ali / Using the third beer on him (transcript line 326) */
    private fun s14() {
        label("s14")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Ahh, that hits the spot.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Drunken Ali"), "Now which of you two adventurers wanted to know where Ali's nephew is?")
        player(ChatAnim.NEUTRAL, "I think you're seeing double.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Is this a double? No wonder I feel sick...")
        player(ChatAnim.NEUTRAL, "Look, all I want to know is the whereabouts of Ali Morrisane's nephew.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Now is that his nephew from his side or his wife's? They have a huge family you see. I remember...")
        player(ChatAnim.NEUTRAL, "No, no, no. Stop right there. You are not going to fool me into buying you another beer without first giving me some useful information.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Drunken Ali"), "But my lips are so dry, how can I possibly continue?")
        player(ChatAnim.NEUTRAL, "Well if your lips are dry, I'll have to wring you like a wet cloth and squeeze out enough booze to fill another tankard. I'd reckon it would hurt though.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Drunken Ali"), "I see. Don't worry about me, I'll just have to soldier on. Now what do you want to know?")
        player(ChatAnim.HALF_ASKING, "For the last time, where is Ali Morrisane's nephew?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Oh, I don't know.")
        player(ChatAnim.HALF_ASKING, "Seriously?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Wait, wait! The last I heard he was in trouble with those gangs hanging around town. You won't get any answers out of them, though, not while they're feuding. Maybe if you were to solve that little problem...")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Drunken Ali"), "Anyway, is there any chance of another beer?")
        player(ChatAnim.HALF_ASKING, "What do you think?")
        exec { p, n -> h.varbit(p, n, 318, 2, 3) }
        exec { p, n -> h.varbit(p, n, 334, 1, 2) }
        goto("END")
    }

    /** Asking the locals / Talking to Drunken Ali / After the third beer (transcript line 351) */
    private fun s15() {
        label("s15")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "What were we talking about again? Yes yes, when I was a boy... no, that's not it.")
        goto("END")
    }

    /** Asking the locals / Talking to Drunken Ali / Using an item other than a beer on him (transcript line 355) */
    private fun s16() {
        label("s16")
        npc(ChatAnim.NEUTRAL, h.head(this, "Drunken Ali"), "Eh? What's this? I don't want that, get me a beer.")
        goto("END")
    }

    /** Asking the gangs / Talking to a Bandit (transcript line 362) */
    private fun s18() {
        label("s18")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Bandit"), "What do you want?")
        player(ChatAnim.NEUTRAL, "I am trying to get to the bottom of this feud between you and the Menaphites.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Bandit"), "What's it to you?")
        player(ChatAnim.NEUTRAL, "I'm just trying to understand why thieves of your repute would stoop to their level.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "Well, if memory serves me correctly, I think the hostilities began when they robbed one of our camels. A heinous crime.")
        player(ChatAnim.HALF_ASKING, "So if they offered a camel back as a gesture of goodwill, would you and the rest of the bandits cease your hostilities?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "Those Menaphites would never do that. They have no sense of honour.")
        player(ChatAnim.HALF_ASKING, "But if they did?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "I suppose so.")
        exec { p, n -> h.varbit(p, n, 315, 0, 1) }
        goto("END")
    }

    /** Asking the gangs / Talking to a Menaphite Thug (transcript line 378) */
    private fun s19() {
        label("s19")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Menaphite Thug"), "What do you want?")
        player(ChatAnim.NEUTRAL, "I am trying to figure out the feud that exists between you and the Bandits.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Not much to figure out there, the problem is those thieving bandits.")
        player(ChatAnim.HALF_ASKING, "In what way?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "They are always stealing, starting fights and disrupting the lives of the townsfolk.")
        player(ChatAnim.NEUTRAL, "Word has it that the Menaphites are also involved in unsavoury behaviour.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Well, we also steal, start fights, and disrupt lives - but we do it with class! And the bandits definitely started it.")
        player(ChatAnim.HALF_ASKING, "How did 'they' start it?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "I can scarcely remember, it's been so long.")
        player(ChatAnim.NEUTRAL, "Go on try.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "I think our leader once mentioned that they robbed one of our camels. A heinous crime around these parts.")
        player(ChatAnim.HALF_ASKING, "So if they offered a camel as a gesture of goodwill would you agree to cease hostilities?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Those bandits would never agree to that. They couldn't afford even the mangiest excuse for a camel, never mind the desert traversing, four legged beauty that we would demand.")
        player(ChatAnim.HALF_ASKING, "But if they did?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Well, I suppose so.")
        exec { p, n -> h.varbit(p, n, 315, 1, 3) }
        exec { p, n -> h.varbit(p, n, 334, 2, 3) }
        player(ChatAnim.NEUTRAL, "Maybe if I got both gangs a camel, I could use the mutual good will to find out what happened to Ali's nephew.")
        goto("END")
    }

    /** Acquiring some camels / Talking to Ali the Camel Man (transcript line 408) */
    private fun s21() {
        label("s21")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Welcome to my discount camel store. Can I help you with anything?")
        goto("s21_menu1")
        label("s21_menu1")
        options(DialogueOption("s21_o2", "A discount camel store?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o411") }, DialogueOption("s21_o3", "Tell me about this town.", skipPlayer = true) { p, n -> h.show(p, n, "s21.o413") }, DialogueOption("s21_o4", "Lovely day isn't it?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o415") }, DialogueOption("s21_o5", "Are those camels around the side for sale?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o417") }, DialogueOption("s21_o23", "I'm looking for Ali from Pollnivneach.", skipPlayer = true) { p, n -> h.show(p, n, "s21.o484") }, title = "Select an Option")
        label("s21_o2")
        exec { p, n -> h.picked(p, n, "s21.o411") }
        goto("s4_o2")
        label("s21_o3")
        exec { p, n -> h.picked(p, n, "s21.o413") }
        goto("s4_o12")
        label("s21_o4")
        exec { p, n -> h.picked(p, n, "s21.o415") }
        goto("s4_o20")
        label("s21_o5")
        exec { p, n -> h.picked(p, n, "s21.o417") }
        player(ChatAnim.HALF_ASKING, "Are those camels around the side for sale?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Those two camels around the side are already sold.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "But you are in luck - I have another two beautiful camels arriving soon from the best stable in all of Al Kharid.")
        player(ChatAnim.NEUTRAL, "Excellent! Although another two ugly camels would have been fine, I think.")
        goto("s21_menu6")
        label("s21_menu6")
        options(DialogueOption("s21_o7", "Can you tell me a little about them?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o423") }, DialogueOption("s21_o11", "What price do you want for both of them?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o436") }, title = "Select an Option")
        label("s21_o7")
        exec { p, n -> h.picked(p, n, "s21.o423") }
        player(ChatAnim.HALF_ASKING, "Can you tell me a little about them?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Well Sandy, the female camel, is a placid beast. At 20 years of age she comes from a prestigious line of camels - her mother was part of the Emir's baggage train!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Lumps, on the other hand, is a 15 year old male. He's a bit surly and prone to bouts of stubbornness. However, he more than makes up for this failing with his immense strength and stamina.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Both of them are of the 'Camelus Horribleus' family, a rare breed only found in this area of Gielinor. It is...")
        player(ChatAnim.NEUTRAL, "Ok, ok, that's enough! They're camels, I get it.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s21_menu8")
        label("s21_menu8")
        options(DialogueOption("s21_o9", "Well yes, actually I would like to ask about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s21.o431") }, DialogueOption("s21_o10", "No, but thanks for your time.", skipPlayer = true) { p, n -> h.show(p, n, "s21.o433") }, title = "Select an Option")
        label("s21_o9")
        exec { p, n -> h.picked(p, n, "s21.o431") }
        goto("s21_menu1")
        label("s21_o10")
        exec { p, n -> h.picked(p, n, "s21.o433") }
        player(ChatAnim.NEUTRAL, "No, but thanks for your time.")
        goto("END")
        label("s21_o11")
        exec { p, n -> h.picked(p, n, "s21.o436") }
        player(ChatAnim.HALF_ASKING, "What price do you want for both of them?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "One cannot put a price on these beauties, they are precious beyond the worth of the crass value of gold coins!")
        goto("s21_menu12")
        label("s21_menu12")
        options(DialogueOption("s21_o13", "So can I have them for free then?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o440") }, DialogueOption("s21_o14", "Would 200 gold coins for the pair of them do?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o445") }, DialogueOption("s21_o15", "Would 500 gold coins for the pair of them do?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o450") }, DialogueOption("s21_o19", "Would 1000 gold coins for the pair of them do?", skipPlayer = true) { p, n -> h.show(p, n, "s21.o467") }, title = "Select an Option")
        label("s21_o13")
        exec { p, n -> h.picked(p, n, "s21.o440") }
        player(ChatAnim.HALF_ASKING, "So can I have them for free then?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Are you trying to be funny?")
        player(ChatAnim.HALF_ASKING, "Perhaps I could make another offer?")
        goto("s21_menu12")
        label("s21_o14")
        exec { p, n -> h.picked(p, n, "s21.o445") }
        player(ChatAnim.HALF_ASKING, "Would 200 gold coins for the pair of them do?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Pah! That might buy you a mangy, flea-infested sheep if you're lucky. Don't insult me.")
        player(ChatAnim.HALF_ASKING, "Perhaps I could make another offer?")
        goto("s21_menu12")
        label("s21_o15")
        exec { p, n -> h.picked(p, n, "s21.o450") }
        player(ChatAnim.HALF_ASKING, "Would 500 gold coins for the pair of them do?")
        exec { p, n -> when { h.cond(p, n, "s21.c452") -> loadLabel(p, "s21_c16"); h.cond(p, n, "s21.c455") -> loadLabel(p, "s21_c17"); h.cond(p, n, "s21.c458") -> loadLabel(p, "s21_c18") } }
        goto("END")
        label("s21_c16")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "I would consider giving them to you if you were able to look after them. But it is abundantly clear that you've got your hands - and your inventory - full at the moment.")
        goto("END")
        label("s21_c17")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "You don't even have that much money do you? Come back when you're able to make a proper offer and stop wasting my time.")
        goto("END")
        label("s21_c18")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "I suppose I can silence my moral objections for that.")
        exec { p, n -> h.varbit(p, n, 334, 3, 4) }
        exec { p, n -> h.act(p, n, "s21.b463") }
        line("Ali the discount camel seller gives you a receipt for the camels in return for 500 gold coins.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Here are the receipts for the camels, so that you can pick them up as soon as I get them in.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s21_o19")
        exec { p, n -> h.picked(p, n, "s21.o467") }
        player(ChatAnim.HALF_ASKING, "Would 1,000 gold coins for the pair of them do?")
        exec { p, n -> when { h.cond(p, n, "s21.c469") -> loadLabel(p, "s21_c20"); h.cond(p, n, "s21.c472") -> loadLabel(p, "s21_c21"); h.cond(p, n, "s21.c475") -> loadLabel(p, "s21_c22") } }
        goto("END")
        label("s21_c20")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "I would consider giving them to you if you were able to look after them. But it is abundantly clear that you've got your hands - and your inventory - full at the moment.")
        goto("END")
        label("s21_c21")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "You don't even have that much money do you? Come back when you're able to make a proper offer and stop wasting my time.")
        goto("END")
        label("s21_c22")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "You are too generous. I would have sold them for half of that!")
        exec { p, n -> h.varbit(p, n, 334, 3, 4) }
        exec { p, n -> h.act(p, n, "s21.b480") }
        line("Ali the discount camel seller gives you a receipt for the camels in return for 1,000 gold coins.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Here are the receipts for the camels, so that you can pick them up as soon as I get them in.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s21_o23")
        exec { p, n -> h.picked(p, n, "s21.o484") }
        goto("s4_o25")
    }

    /** Now we have camels / Talking to Ali the Camel Man again (transcript line 489) */
    private fun s23() {
        label("s23")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Hello! Welcome back to my discount camel store. How are those camels getting along?")
        goto("s23_menu1")
        label("s23_menu1")
        options(DialogueOption("s23_o2", "About those camels. I've lost the receipt. Can I have another?", skipPlayer = true) { p, n -> h.show(p, n, "s23.o492") }, DialogueOption("s23_o6", "Tell me about this town.", skipPlayer = true) { p, n -> h.show(p, n, "s23.o504") }, DialogueOption("s23_o7", "Lovely day isn't it?", skipPlayer = true) { p, n -> h.show(p, n, "s23.o506") }, DialogueOption("s23_o8", "I decided to get rid of the camels.", skipPlayer = true) { p, n -> h.show(p, n, "s23.o508") }, DialogueOption("s23_o13", "I'm looking for Ali from Pollnivneach.", skipPlayer = true) { p, n -> h.show(p, n, "s23.o528") }, title = "Select an Option")
        label("s23_o2")
        exec { p, n -> h.picked(p, n, "s23.o492") }
        player(ChatAnim.HALF_ASKING, "About those camels. I've lost the receipt, can I have another?")
        exec { p, n -> when { h.cond(p, n, "s23.c494") -> loadLabel(p, "s23_c3"); h.cond(p, n, "s23.c497") -> loadLabel(p, "s23_c4"); h.cond(p, n, "s23.c500") -> loadLabel(p, "s23_c5") } }
        goto("END")
        label("s23_c3")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "I think you're trying to con me into giving you an extra receipt.")
        goto("END")
        label("s23_c4")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Come back to me when you're not so burdened.")
        goto("END")
        label("s23_c5")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "No problem, There you go.")
        exec { p, n -> h.act(p, n, "s23.a502") }
        goto("END")
        label("s23_o6")
        exec { p, n -> h.picked(p, n, "s23.o504") }
        goto("s4_o12")
        label("s23_o7")
        exec { p, n -> h.picked(p, n, "s23.o506") }
        goto("s4_o20")
        label("s23_o8")
        exec { p, n -> h.picked(p, n, "s23.o508") }
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Why? did they not please you?")
        goto("s23_menu9")
        label("s23_menu9")
        options(DialogueOption("s23_o10", "No, they didn't. I sold them as Kebab meat!", skipPlayer = true) { p, n -> h.show(p, n, "s23.o511") }, DialogueOption("s23_o11", "I'm not really a camel person, so I gave them to a better owner.", skipPlayer = true) { p, n -> h.show(p, n, "s23.o515") }, DialogueOption("s23_o12", "I decided to try and use them to end the hostilities between the two gangs.", skipPlayer = true) { p, n -> h.show(p, n, "s23.o521") }, title = "Select an Option")
        label("s23_o10")
        exec { p, n -> h.picked(p, n, "s23.o511") }
        player(ChatAnim.NEUTRAL, "No, they didn't. I sold them as Kebab meat!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Nooooo! Not Sandy and Lumps! You beast! Get out of my shop this instant!")
        goto("END")
        label("s23_o11")
        exec { p, n -> h.picked(p, n, "s23.o515") }
        player(ChatAnim.NEUTRAL, "I'm not really a camel person, so I gave them to a better owner.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "That's very responsible of you. Too many people let their camels run feral through the desert, instead of sending them to happy homes.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "You want to watch out for those feral camels, you know.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s23_o12")
        exec { p, n -> h.picked(p, n, "s23.o521") }
        player(ChatAnim.NEUTRAL, "I decided to try and use them to end the hostilities between the two gangs.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "A noble purpose for two noble beasts! Did you succeed?")
        player(ChatAnim.NEUTRAL, "Still working on that, I'm afraid.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Well, I wish you the best of luck.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Is there anything else I can help you with?")
        goto("s4_menu6")
        label("s23_o13")
        exec { p, n -> h.picked(p, n, "s23.o528") }
        goto("s4_o25")
    }

    /** Now we have camels / Talking to a Menaphite Thug (transcript line 531) */
    private fun s24() {
        label("s24")
        player(ChatAnim.NEUTRAL, "Good news, the bandits have agreed to give you a camel in order to restore peace.")
        exec { p, n -> when { h.cond(p, n, "s24.c533") -> loadLabel(p, "s24_c1"); h.cond(p, n, "s24.c537") -> loadLabel(p, "s24_c2") } }
        goto("END")
        label("s24_c1")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Menaphite Thug"), "So where's the camel?")
        player(ChatAnim.NEUTRAL, "Um... I'll get back to you on that.")
        goto("END")
        label("s24_c2")
        exec { p, n -> h.act(p, n, "s24.b538") }
        line("You hand the doorman a sales receipt for the camel.")
        exec { p, n -> h.varbit(p, n, 316, 0, 2) }
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "A mere receipt? For a discount camel? I knew those bandits were cheap! Tell them that we have changed our minds and demand 10 camels in return for our")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "mercy.")
        player(ChatAnim.HALF_ASKING, "Oh no... why do I bother?")
        goto("END")
    }

    /** Now we have camels / Talking to a Bandit (transcript line 547) */
    private fun s25() {
        label("s25")
        player(ChatAnim.NEUTRAL, "Good news, the Menaphites have agreed to give you a camel in order to restore peace.")
        exec { p, n -> when { h.cond(p, n, "s25.c549") -> loadLabel(p, "s25_c1"); h.cond(p, n, "s25.c553") -> loadLabel(p, "s25_c2") } }
        goto("END")
        label("s25_c1")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Bandit"), "So where's the camel?")
        player(ChatAnim.NEUTRAL, "Um... I'll get back to you on that.")
        goto("END")
        label("s25_c2")
        exec { p, n -> h.act(p, n, "s25.b554") }
        line("You hand the guard a sales receipt for the camel.")
        exec { p, n -> h.varbit(p, n, 316, 2, 3) }
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "What's this? A mere promise of a camel? From a discount camel store? I knew those Menaphites were cowards. Tell them that we have changed our minds and demand 10 full-price camels in return for our")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "mercy.")
        player(ChatAnim.HALF_ASKING, "Oh no... why do I bother?")
        exec { p, n -> h.varbit(p, n, 334, 4, 5) }
        player(ChatAnim.NEUTRAL, "The camel approach doesn't seem to be working. Perhaps I should be more direct and try to join one of the gangs.")
        goto("END")
    }

    /** Joining a gang / Talking to Ali the Mayor (transcript line 569) */
    private fun s27() {
        label("s27")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "I really can't chat for very long, the recent escalation in crime has me run off my feet. There are muggings and burglaries happening in broad daylight! It's really not on.")
        goto("END")
    }

    /** Joining a gang / Talking to Ali the Camel Man (transcript line 573) */
    private fun s28() {
        label("s28")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Hello! Welcome back to my discount camel store. How are those camels getting along?")
        goto("s28_menu1")
        label("s28_menu1")
        options(DialogueOption("s28_o2", "A discount camel store?", skipPlayer = true) { p, n -> h.show(p, n, "s28.o576") }, DialogueOption("s28_o3", "Tell me about this town.", skipPlayer = true) { p, n -> h.show(p, n, "s28.o578") }, DialogueOption("s28_o4", "Lovely day isn't it?", skipPlayer = true) { p, n -> h.show(p, n, "s28.o580") }, DialogueOption("s28_o5", "I decided to get rid of the camels.", skipPlayer = true) { p, n -> h.show(p, n, "s28.o582") }, DialogueOption("s28_o6", "I'm looking for Ali from Pollnivneach.", skipPlayer = true) { p, n -> h.show(p, n, "s28.o584") }, title = "Select an Option")
        label("s28_o2")
        exec { p, n -> h.picked(p, n, "s28.o576") }
        goto("s4_o2")
        label("s28_o3")
        exec { p, n -> h.picked(p, n, "s28.o578") }
        goto("s4_o12")
        label("s28_o4")
        exec { p, n -> h.picked(p, n, "s28.o580") }
        goto("s4_o20")
        label("s28_o5")
        exec { p, n -> h.picked(p, n, "s28.o582") }
        goto("s23_o8")
        label("s28_o6")
        exec { p, n -> h.picked(p, n, "s28.o584") }
        goto("s4_o25")
    }

    /** Joining a gang / Talking to a Bandit (transcript line 587) */
    private fun s29() {
        label("s29")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Bandit"), "Good day adventurer. Have you come with the Menaphite peace offering?")
        player(ChatAnim.NEUTRAL, "Umm... no. Not yet. Actually I've come to ask about something else.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "We can talk once you bring back the Menaphites' full peace offering.")
        goto("END")
    }

    /** Joining a gang / Talking to a Menaphite Thug (transcript line 594) */
    private fun s30() {
        label("s30")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Greetings Adventurer, Ali wants to have a word with you.")
        player(ChatAnim.HALF_ASKING, "Really? Which one?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Ali, our Chief of Operations. He should be somewhere nearby the tent.")
        player(ChatAnim.NEUTRAL, "Thanks.")
        goto("END")
    }

    /** Joining a gang / Talking to Ali the Operator (transcript line 601) */
    private fun s31() {
        label("s31")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "You seem to be a man of action. We could do with more people like you to sort those despicable bandits out.")
        player(ChatAnim.NEUTRAL, "Yeah, those pesky bandits!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "So will you join us in our fight to wipe them out?")
        goto("s31_menu1")
        label("s31_menu1")
        options(DialogueOption("s31_o2", "Yes, of course, those bandits should be taught a lesson.", skipPlayer = true) { p, n -> h.show(p, n, "s31.o606") }, DialogueOption("s31_o10", "Perhaps later, I'm quite busy at the moment.", skipPlayer = true) { p, n -> h.show(p, n, "s31.o647") }, title = "Select an Option")
        label("s31_o2")
        exec { p, n -> h.picked(p, n, "s31.o606") }
        player(ChatAnim.NEUTRAL, "Yes, of course, those pesky bandits should be taught a lesson.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Good choice my friend, together we will crush them.")
        player(ChatAnim.HALF_ASKING, "So when do we start?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Slow down, slow down. First you must prove yourself capable and trustworthy.")
        player(ChatAnim.HALF_ASKING, "How will I manage that?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Don't worry about that, I'll just set you a few jobs to do.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "As you might have gathered we have a less-than- sparkling reputation around here.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "So I want you to foster this reputation and grow it.")
        player(ChatAnim.HALF_ASKING, "What exactly does that mean?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "It means that I want you to go out into the town and pickpocket three villagers, then report back to me.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "If you have any problems don't be afraid to ask for some advice.")
        player(ChatAnim.NEUTRAL, "Oh right, thanks.")
        exec { p, n -> h.varbit(p, n, 334, 5, 6) }
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
        label("s31_menu3")
        options(DialogueOption("s31_o4", "Yes I'd like to ask you about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s31.o624") }, DialogueOption("s31_o9", "No thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s31.o644") }, title = "Select an Option")
        label("s31_o4")
        exec { p, n -> h.picked(p, n, "s31.o624") }
        player(ChatAnim.NEUTRAL, "Yes I'd like to ask you about something else.")
        goto("s31_menu5")
        label("s31_menu5")
        options(DialogueOption("s31_o6", "Tell me about yourself.", skipPlayer = true) { p, n -> h.show(p, n, "s31.o627") }, DialogueOption("s31_o7", "Tell me about the other people in the town.", skipPlayer = true) { p, n -> h.show(p, n, "s31.o632") }, DialogueOption("s31_o8", "I'm looking for Ali.", skipPlayer = true) { p, n -> h.show(p, n, "s31.o637") }, title = "Select an Option")
        label("s31_o6")
        exec { p, n -> h.picked(p, n, "s31.o627") }
        player(ChatAnim.NEUTRAL, "Tell me about yourself.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "That information is available on a need to know basis and right now, you don't need to know.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
        label("s31_o7")
        exec { p, n -> h.picked(p, n, "s31.o632") }
        player(ChatAnim.NEUTRAL, "Tell me about the other people in the town.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Sheep, ready for the slau... hang on. I shouldn't be telling you that. Just forget I said anything.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
        label("s31_o8")
        exec { p, n -> h.picked(p, n, "s31.o637") }
        player(ChatAnim.NEUTRAL, "I'm looking for Ali.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Can you be a bit more specific? Everyone here is called Ali.")
        player(ChatAnim.NEUTRAL, "So I noticed. Well, he has an uncle called Ali Morrisane, a market vendor in Al Kharid. That's all I really know about him.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Say no more. I know just the Ali you mean - that little snake robbed me too! If we work together perhaps we can catch him and teach him a lesson.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
        label("s31_o9")
        exec { p, n -> h.picked(p, n, "s31.o644") }
        player(ChatAnim.NEUTRAL, "No thanks.")
        goto("END")
        label("s31_o10")
        exec { p, n -> h.picked(p, n, "s31.o647") }
        player(ChatAnim.NEUTRAL, "Perhaps later, I'm quite busy at the moment.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Tell me when you are ready. This deed should not be undertaken lightly.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
    }

    /** Learning to steal / Talking to Ali the Operator again (transcript line 655) */
    private fun s33() {
        label("s33")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "How is the pickpocketing going?")
        player(ChatAnim.NEUTRAL, "I haven't started yet. I'm still psyching myself up to it.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Don't take all day, time is getting on and there are still plenty of foul deeds to be done.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
    }

    /** Learning to steal / Talking to a Bandit (transcript line 662) */
    private fun s34() {
        label("s34")
        player(ChatAnim.NEUTRAL, "Good day.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "Get out of here, you Menaphite dog!")
        goto("END")
    }

    /** Learning to steal / Talking to the Cowardly Bandit (transcript line 667) */
    private fun s35() {
        label("s35")
        player(ChatAnim.NEUTRAL, "Good day.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Cowardly Bandit"), "Get out of here, you Menaphite dog!")
        player(ChatAnim.NEUTRAL, "What was that? Are you looking for a fight.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Cowardly Bandit"), "Me? No, no, I was just, er, complimenting your, that is - don't kill me, please!")
        player(ChatAnim.NEUTRAL, "I wouldn't waste my time.")
        goto("END")
    }

    /** Learning to steal / Talking to a Menaphite Thug (transcript line 675) */
    private fun s36() {
        label("s36")
        player(ChatAnim.NEUTRAL, "Hi.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Tumeken be praised, you have seen the error of your ways. May Elidinis the river goddess bless your lands.")
        player(ChatAnim.NEUTRAL, "I was wondering if I could ask you about something.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "You're better off asking Ali the Operator. He's the brains behind the whole operation.")
        goto("END")
    }

    /** Picking another pocket / Trying to pickpocket a villager again (transcript line 693) */
    private fun s38() {
        label("s38")
        exec { p, n -> h.overhead(p, n, "Villager", "I know your tricks, thief.") }
        exec { p, n -> h.overhead(p, n, "Villager", "You won't get my purse.") }
        exec { p, n -> h.act(p, n, "s38.a696") }
        goto("END")
    }

    /** Picking another pocket / Talking to Ali the Operator (transcript line 699) */
    private fun s39() {
        label("s39")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "How is the pickpocketing going? Need a hand?")
        goto("s39_menu1")
        label("s39_menu1")
        options(DialogueOption("s39_o2", "Yeah, I could do with a bit of advice.", skipPlayer = true) { p, n -> h.show(p, n, "s39.o702") }, DialogueOption("s39_o3", "Nah, no problems here. I want to ask you about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s39.o709") }, title = "Select an Option")
        label("s39_o2")
        exec { p, n -> h.picked(p, n, "s39.o702") }
        player(ChatAnim.NEUTRAL, "Yeah, I could do with a bit of advice.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "If you can't achieve your goal directly, try adding another element into the equation, like a distraction.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Do you know what I mean?")
        player(ChatAnim.NEUTRAL, "I think so.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
        label("s39_o3")
        exec { p, n -> h.picked(p, n, "s39.o709") }
        player(ChatAnim.NEUTRAL, "Nah no problems here. I actually wanted to ask you about something else.")
        player(ChatAnim.NEUTRAL, "Yes I'd like to ask you about something else.")
        goto("s31_menu5")
    }

    /** Picking another pocket / Talking to a Street urchin (transcript line 714) */
    private fun s40() {
        label("s40")
        exec { p, n -> h.varbit(p, n, 332, 0, 1) }
        player(ChatAnim.NEUTRAL, "Hey kid, come here!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "What do you want?")
        player(ChatAnim.HALF_ASKING, "I need a little help, do you want to make some easy money?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "That depends.")
        player(ChatAnim.NEUTRAL, "Do you see that villager over there? If you could distract him for a bit I'll give you 10 gold coins.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Is that it?")
        player(ChatAnim.NEUTRAL, "That's it!")
        exec { p, n -> when { h.cond(p, n, "s40.c725") -> loadLabel(p, "s40_c2"); else -> loadLabel(p, "s40_after1") } } // no condition met: on to the rest (the label below is a stage of its own)
        label("s40_c2")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Listen, you're crazy. I can't see anyone to distract.")
        goto("END")
        label("s40_after1")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Okay, I see them. Here I go!")
        exec { p, n -> h.varbit(p, n, 334, 7, 8) }
        exec { p, n -> h.overhead(p, n, "Street urchin", "Hey you, camel features! Come here.") }
        exec { p, n -> h.overhead(p, n, "Villager", "Excuse me?") }
        exec { p, n -> h.varbit(p, n, 334, 8, 9) }
        exec { p, n -> h.varbit(p, n, 340, 1, 2) }
        goto("END")
    }

    /** Pickpocketing part three / Talking to a Street urchin / First time after the distraction (transcript line 748) */
    private fun s43() {
        label("s43")
        player(ChatAnim.NEUTRAL, "Hey there!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Did you see the way I distracted that guy? Man, I'm one smooth operator!")
        player(ChatAnim.NEUTRAL, "You did good, kid.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "So where's my money?")
        goto("s43_menu1")
        label("s43_menu1")
        options(DialogueOption("s43_o2", "What money?", skipPlayer = true) { p, n -> h.show(p, n, "s43.o754") }, DialogueOption("s43_o3", "Here you go, thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s43.o767") }, title = "Select an Option")
        label("s43_o2")
        exec { p, n -> h.picked(p, n, "s43.o754") }
        player(ChatAnim.HALF_ASKING, "What money?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Don't play stupid with me, I'm better at it. Where's my money?")
        player(ChatAnim.NEUTRAL, "Oh, that money! I don't think you deserve it!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Liar, thief!")
        player(ChatAnim.NEUTRAL, "How observant of you!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Give me my money!")
        player(ChatAnim.NEUTRAL, "Make me!")
        exec { p, n -> h.varbit(p, n, 319, 0, 2) }
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "You'll be sorry!")
        goto("END")
        label("s43_o3")
        exec { p, n -> h.picked(p, n, "s43.o767") }
        exec { p, n -> h.varbit(p, n, 319, 0, 1) }
        player(ChatAnim.NEUTRAL, "Here you go, thanks.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Thanks " + h.sir(player) + ", I didn't think you would hold up your side of the deal. There's not much honour amongst thieves, you know.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Well do you need any other information then?")
        goto("s43_menu1")
    }

    /** Pickpocketing part three / Talking to a Street urchin / After denying them the money earlier (transcript line 776) */
    private fun s44() {
        label("s44")
        player(ChatAnim.NEUTRAL, "Hey there!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Thief! Thief!")
        player(ChatAnim.NEUTRAL, "Shut up! Don't cause any more trouble or you'll regret it.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Give me double and I'll be quiet!")
        exec { p, n -> when { h.cond(p, n, "s44.c781") -> loadLabel(p, "s44_c1"); h.cond(p, n, "s44.c783") -> loadLabel(p, "s44_c2") } }
        goto("END")
        label("s44_c1")
        goto("END")
        label("s44_c2")
        player(ChatAnim.NEUTRAL, "Okay, here you go - you thief.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Better a thief than a liar!")
        exec { p, n -> h.varbit(p, n, 319, 2, 1) }
        goto("END")
    }

    /** Pickpocketing part three / Talking to a Street urchin / Trying the distraction again (transcript line 791) */
    private fun s45() {
        label("s45")
        player(ChatAnim.NEUTRAL, "Hey there!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Hi! Do you want to go rob some more people? I could do with some more money.")
        player(ChatAnim.NEUTRAL, "Okay, let's do it again.")
        exec { p, n -> when { h.cond(p, n, "s45.c795") -> loadLabel(p, "s45_c2"); h.cond(p, n, "s45.c798") -> loadLabel(p, "s45_c3"); else -> loadLabel(p, "s45_after1") } } // no condition met: on to the rest (the label below is a stage of its own)
        label("s45_c2")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "There doesn't seem to be anyone around to rob at the moment. Perhaps we can try again later.")
        goto("END")
        label("s45_c3")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "{{overhead|Hey you, camel features! Come here.}}")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "{{overhead|I know your game guttersnipe.}}")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "{{overhead|???}}")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "{{overhead|You won't fool anyone with that trick again.}}")
        goto("s45_after1")
        label("s45_after1")
        player(ChatAnim.NEUTRAL, "I think I need to try a different tactic. Sorry, kid!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Well do you need any information then?")
        goto("s45_menu4")
        label("s45_menu4")
        options(DialogueOption("s45_o5", "Yes tell me about...", skipPlayer = true) { p, n -> h.show(p, n, "s45.o807") }, DialogueOption("s45_o6", "No thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s45.o809") }, title = "Select an Option")
        label("s45_o5")
        exec { p, n -> h.picked(p, n, "s45.o807") }
        goto("s6_o2")
        label("s45_o6")
        exec { p, n -> h.picked(p, n, "s45.o809") }
        player(ChatAnim.NEUTRAL, "No thanks.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Come back if you need any info about anything in the town.")
        player(ChatAnim.NEUTRAL, "I will do thanks.")
        goto("END")
    }

    /** Pickpocketing part three / Talking to a Street urchin / After failing the distraction again (transcript line 815) */
    private fun s46() {
        label("s46")
        player(ChatAnim.NEUTRAL, "Hey there!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Hi! Do you want to go rob some more people? I could do with some more money.")
        player(ChatAnim.NEUTRAL, "I think I need to try a different tactic. Sorry, kid!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Well do you need any information then?")
        goto("s45_menu4")
    }

    /** Pickpocketing part three / Talking to Ali the Operator (transcript line 822) */
    private fun s47() {
        label("s47")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Having problems?")
        goto("s47_menu1")
        label("s47_menu1")
        options(DialogueOption("s47_o2", "Yeah, I could do with a bit of advice.", skipPlayer = true) { p, n -> h.show(p, n, "s47.o825") }, DialogueOption("s47_o6", "Nah, no problems here. I want to ask you about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s47.o840") }, title = "Select an Option")
        label("s47_o2")
        exec { p, n -> h.picked(p, n, "s47.o825") }
        player(ChatAnim.NEUTRAL, "Yeah, I could do with a bit of advice.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "The distraction tactic isn't working any more?")
        player(ChatAnim.NEUTRAL, "No, they seem to have figured that one out already.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "It is a small town, news spreads fast. Perhaps using a spot of cunning and a bit of brute force might work better.")
        exec { p, n -> when { h.cond(p, n, "s47.c830") -> loadLabel(p, "s47_c3"); h.cond(p, n, "s47.c834") -> loadLabel(p, "s47_c4"); h.cond(p, n, "s47.c837") -> loadLabel(p, "s47_c5") } }
        goto("END")
        label("s47_c3")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Here, take this, it might help.")
        exec { p, n -> h.act(p, n, "s47.b832") }
        line("Ali the Operator motions as if to give you a Blackjack but you decline, as you have no room in your inventory.")
        goto("END")
        label("s47_c4")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "I've already given you a Blackjack, try using it.")
        goto("END")
        label("s47_c5")
        exec { p, n -> h.act(p, n, "s47.b838") }
        line("Ali The Operator hands you a Blackjack made out of oak.")
        goto("END")
        label("s47_o6")
        exec { p, n -> h.picked(p, n, "s47.o840") }
        player(ChatAnim.NEUTRAL, "No problems here. I actually wanted to ask you about something else.")
        player(ChatAnim.NEUTRAL, "Yes I'd like to ask you about something else.")
        goto("s31_menu5")
    }

    /** Pickpocketing part three / Luring a villager (transcript line 845) */
    private fun s48() {
        label("s48")
        player(ChatAnim.NEUTRAL, "Psst. Come here, I want to show you something")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Villager"), "What is it?")
        player(ChatAnim.NEUTRAL, "It's a surprise! Follow me.")
        exec { p, n -> h.varbit(p, n, 334, 9, 10) }
        goto("END")
    }

    /** Welcome to the Menaphites / Talking to Ali the Operator (transcript line 865) */
    private fun s50() {
        label("s50")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Well done! You have finished your first trial.")
        player(ChatAnim.HALF_ASKING, "First trial?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "You didn't think we'd hire you off the back of a couple of pick-pocketings, did you?")
        player(ChatAnim.NEUTRAL, "Ah, of course not.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Good! Now, the next thing you have to do is a spot of burglary.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "The only place worth pilfering around here is the mayor's villa.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "I want you to retrieve his wife's jewels.")
        player(ChatAnim.HALF_ASKING, "Got any advice?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Well I think that a disguise would be a good start. After that I would stake out the place to make sure he's not in.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "You'll need a key to the front door, too.")
        exec { p, n -> when { h.cond(p, n, "s50.c876") -> loadLabel(p, "s50_c1"); h.cond(p, n, "s50.c880") -> loadLabel(p, "s50_c2") } }
        goto("END")
        label("s50_c1")
        player(ChatAnim.NEUTRAL, "I can't carry anything else.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Well then come back to me again when you are ready. Don't be too long.")
        goto("END")
        label("s50_c2")
        exec { p, n -> h.act(p, n, "s50.b881") }
        line("Ali the Operator hands you a set of keys.")
        exec { p, n -> h.varbit(p, n, 334, 12, 13) }
        player(ChatAnim.HALF_ASKING, "Anything else?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "No! Now get going.")
        goto("END")
    }

    /** Staking out the house / Talking to Ali the Operator (transcript line 891) */
    private fun s52() {
        label("s52")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Haven't I helped you enough already?")
        player(ChatAnim.NEUTRAL, "Actually, I'm still having problems getting in.")
        exec { p, n -> when { h.cond(p, n, "s52.c894") -> loadLabel(p, "s52_c1"); h.cond(p, n, "s52.c898") -> loadLabel(p, "s52_c2") } }
        goto("END")
        label("s52_c1")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "So you've lost your keys then. It's lucky I keep a spare pair.")
        exec { p, n -> h.act(p, n, "s52.b896") }
        line("Ali the Operator hands you a set of keys.")
        goto("END")
        label("s52_c2")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "So what's the problem? Have you created a disguise yet?")
        goto("s52_menu3")
        label("s52_menu3")
        options(DialogueOption("s52_o4", "Yes of course.", skipPlayer = true) { p, n -> h.show(p, n, "s52.o901") }, DialogueOption("s52_o5", "Now that you mention it, I'm having a few problems with that.", skipPlayer = true) { p, n -> h.show(p, n, "s52.o906") }, title = "Select an Option")
        label("s52_o4")
        exec { p, n -> h.picked(p, n, "s52.o901") }
        player(ChatAnim.NEUTRAL, "Yes of course.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Then make sure that you stake the place out to make sure neither the mayor or his family are inside.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
        label("s52_o5")
        exec { p, n -> h.picked(p, n, "s52.o906") }
        player(ChatAnim.NEUTRAL, "Now that you mention it, yes I am having problems with the disguise.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "You'll have to create something that will hide your hair and obscure your facial features.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Make sure you're wearing a pair of gloves so that you don't leave any incriminating finger prints.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "You should have all this equipped before you stake out the house.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
    }

    /** Staking out the house / Hiding behind the Cactus (transcript line 914) */
    private fun s53() {
        label("s53")
        exec { p, n -> when { h.cond(p, n, "s53.c915") -> loadLabel(p, "s53_c2"); h.cond(p, n, "s53.c918") -> loadLabel(p, "s53_c3"); h.cond(p, n, "s53.c922") -> loadLabel(p, "s53_c4"); h.cond(p, n, "s53.c925") -> loadLabel(p, "s53_c5"); else -> loadLabel(p, "s53_after1") } } // no condition met: on to the rest (the label below is a stage of its own)
        label("s53_c2")
        exec { p, n -> h.act(p, n, "s53.b916") }
        line("I'd feel a little silly crouching down behind these prickly shrubs for no apparent reason.")
        goto("END")
        label("s53_c3")
        exec { p, n -> h.act(p, n, "s53.b920") }
        line("I need something to cover my hands before I stake out the house. I might leave fingerprints.")
        goto("END")
        label("s53_c4")
        exec { p, n -> h.act(p, n, "s53.b923") }
        line("I need something to disguise my head before I stake out the house. Somebody might spot me.")
        goto("END")
        label("s53_c5")
        exec { p, n -> h.overhead(p, n, "Player", "I better be careful, this cactus is prickly!") }
        goto("s53_after1")
        label("s53_after1")
        exec { p, n -> h.act(p, n, "s53.b927") }
        line("The coast is clear, nobody's home.")
        goto("END")
    }

    /** Breaking and entering / Talking to Ali the Operator (transcript line 935) */
    private fun s55() {
        label("s55")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "What now?")
        exec { p, n -> when { h.cond(p, n, "s55.c937") -> loadLabel(p, "s55_c2"); else -> loadLabel(p, "s55_after1") } } // no condition met: on to the rest (the label below is a stage of its own)
        label("s55_c2")
        player(ChatAnim.NEUTRAL, "I've lost the keys you gave me.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "It's lucky I keep a spare pair.")
        exec { p, n -> h.act(p, n, "s55.b940") }
        line("Ali the Operator hands you a set of keys.")
        goto("END")
        label("s55_after1")
        player(ChatAnim.HALF_ASKING, "I've managed to stake the place out. What should I do now?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Try using those keys I gave you to open the door!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
    }

    /** Breaking and entering / Using the keys on the Mayor's house door (transcript line 948) */
    private fun s56() {
        label("s56")
        exec { p, n -> h.act(p, n, "s56.m949"); sendMessage(p, "You hear a satisfying click as the door unlocks.") }
        exec { p, n -> h.varbit(p, n, 320, 0, 1) }
        goto("END")
    }

    /** Breaking and entering / Speaking to Ali the Operator again (transcript line 956) */
    private fun s57() {
        label("s57")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "What now?")
        player(ChatAnim.NEUTRAL, "I've managed to break in, but I'm unable to get the jewels.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Then search the house more thoroughly! Everything you need should be there.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
    }

    /** Breaking and entering / Searching the Mayor's Study desk (transcript line 963) */
    private fun s58() {
        label("s58")
        exec { p, n -> h.act(p, n, "s58.b964") }
        line("You find an interesting note on the desk.")
        exec { p, n -> when { h.cond(p, n, "s58.c965") -> loadLabel(p, "s58_c2"); h.cond(p, n, "s58.c967") -> loadLabel(p, "s58_c3"); else -> loadLabel(p, "s58_after1") } } // no condition met: on to the rest (the label below is a stage of its own)
        label("s58_c2")
        exec { p, n -> h.act(p, n, "s58.m966"); sendMessage(p, "You don't have enough room in your inventory to take it.") }
        goto("s58_after1")
        label("s58_c3")
        exec { p, n -> h.act(p, n, "s58.a968") }
        goto("s58_after1")
        label("s58_after1")
        goto("END")
    }

    /** Breaking and entering / Searching the Mayor's Bed (transcript line 971) */
    private fun s59() {
        label("s59")
        exec { p, n -> h.act(p, n, "s59.b972") }
        line("You find a flattened note under the mattress.")
        exec { p, n -> when { h.cond(p, n, "s59.c973") -> loadLabel(p, "s59_c2"); h.cond(p, n, "s59.c975") -> loadLabel(p, "s59_c3"); else -> loadLabel(p, "s59_after1") } } // no condition met: on to the rest (the label below is a stage of its own)
        label("s59_c2")
        exec { p, n -> h.act(p, n, "s59.m974"); sendMessage(p, "You don't have enough room in your inventory to take it.") }
        goto("s59_after1")
        label("s59_c3")
        exec { p, n -> h.act(p, n, "s59.a976") }
        goto("s59_after1")
        label("s59_after1")
        goto("END")
    }

    /** Breaking and entering / Searching the Mayor's Landscape (transcript line 979) */
    private fun s60() {
        label("s60")
        exec { p, n -> h.act(p, n, "s60.b980") }
        line("On the wall hangs a rather nondescript picture. On closer inspection you notice that it's covering something: a safe.")
        exec { p, n -> h.act(p, n, "s60.a981") }
        exec { p, n -> when { h.cond(p, n, "s60.c983") -> loadLabel(p, "s60_c1"); h.cond(p, n, "s60.c986") -> loadLabel(p, "s60_c2"); h.cond(p, n, "s60.c988") -> loadLabel(p, "s60_c3") } }
        goto("END")
        label("s60_c1")
        exec { p, n -> h.act(p, n, "s60.b984") }
        line("A rather loud clank reverberates from the safe. It sounds as if you've gotten the combination wrong. You wonder how many more attempts you have before the safe permanently locks itself.")
        goto("END")
        label("s60_c2")
        exec { p, n -> h.act(p, n, "s60.m987"); sendMessage(p, "Clank!! That must be the safe resetting itself.") }
        goto("END")
        label("s60_c3")
        exec { p, n -> when { h.cond(p, n, "s60.c989") -> loadLabel(p, "s60_c4"); h.cond(p, n, "s60.c992") -> loadLabel(p, "s60_c5") } }
        goto("END")
        label("s60_c4")
        exec { p, n -> h.act(p, n, "s60.b990") }
        line("The mayor's jewels are contained within the safe, however you have no room in your inventory to take them.")
        goto("END")
        label("s60_c5")
        exec { p, n -> h.varbit(p, n, 334, 14, 15) }
        exec { p, n -> h.act(p, n, "s60.b996") }
        line("You remove the jewels from the safe.")
        goto("END")
    }

    /** Now you've stolen the jewels / Talking to Ali the Mayor (transcript line 1001) */
    private fun s62() {
        label("s62")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "I really can't chat for very long, the recent escalation in crime has me run off my feet. Just a short while ago even my own house was robbed. This cannot continue.")
        goto("END")
    }

    /** Now you've stolen the jewels / Talking to Ali the Operator (transcript line 1005) */
    private fun s63() {
        label("s63")
        player(ChatAnim.NEUTRAL, "I've completed your task.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Impressive, I didn't expect you to crack that safe so quickly. Did you have help?")
        player(ChatAnim.NEUTRAL, "Of course not, although the mayor did leave a number of hints lying around.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "That man is a fool. Now give me the jewels.")
        exec { p, n -> when { h.cond(p, n, "s63.c1010") -> loadLabel(p, "s63_c1"); h.cond(p, n, "s63.c1014") -> loadLabel(p, "s63_c2") } }
        goto("END")
        label("s63_c1")
        player(ChatAnim.NEUTRAL, "Actually I seem to have misplaced them.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "You are trying my patience. Hurry back with the jewels. Don't disappoint me.")
        goto("END")
        label("s63_c2")
        exec { p, n -> h.varbit(p, n, 339, 0, 1) }
        exec { p, n -> h.act(p, n, "s63.b1018") }
        line("You hand Ali the Operator the jewels.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Now, your final task is one of the upmost importance. It has come to my attention that there is a traitor in our midst.")
        player(ChatAnim.HALF_ASKING, "Oh really?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Yes, and I want you to root them out.")
        player(ChatAnim.HALF_ASKING, "Why me?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Because I feel like I can trust you. You don't have the emotional baggage that comes with playing the villain your entire life.")
        exec { p, n -> h.varbit(p, n, 334, 15, 16) }
        player(ChatAnim.NEUTRAL, "Aw! You can count on me to find the traitor.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Well then get to it.")
        goto("END")
    }

    /** Searching for the traitor / Talking to Ali the Operator (transcript line 1033) */
    private fun s65() {
        label("s65")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "How is the search for the traitor going?")
        player(ChatAnim.NEUTRAL, "Still no breakthrough.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Make sure you interview our other members. They may know more than they let on.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
    }

    /** Searching for the traitor / Talking to a Menaphite Thug (transcript line 1040) */
    private fun s66() {
        label("s66")
        player(ChatAnim.HALF_ASKING, "I was wondering if you could help me?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Tell me what your problem is and I'll see what I can do.")
        player(ChatAnim.HALF_ASKING, "I've heard there's a traitor among the Menaphites. What do you know about it?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "It wasn't me, I swear!")
        player(ChatAnim.HALF_ASKING, "Really? So what do you know?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "I just can't believe one of my friends could be a traitor.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Well, I suppose there is Traitorous Ali.")
        player(ChatAnim.HALF_ASKING, "'Traitorous Ali'?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Oh yes. The most untrustworthy, backstabbing little rat to scamper across Tumeken's fair desert. He'd sell his own mother to slavers if he hadn't already betrayed her and had her locked up for the last job he pulled.")
        player(ChatAnim.NEUTRAL, "I suppose the name is a bit of a giveaway.")
        player(ChatAnim.HALF_ASKING, "That was a little too simple, are you sure it was him?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "Positive, he was turned by the offer of a set of waterproofs and a ride on a camel.")
        player(ChatAnim.NEUTRAL, "I see he drives a hard bargain.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Menaphite Thug"), "Well what can I say? We don't call him 'Ali of the Good Decisions', do we?")
        exec { p, n -> h.varbit(p, n, 342, 0, 1) }
        goto("END")
    }

    /** Searching for the traitor / Talking to Ali the Operator again (transcript line 1060) */
    private fun s67() {
        label("s67")
        player(ChatAnim.NEUTRAL, "I have discovered the identity of the traitor. It was...")
        player(ChatAnim.NEUTRAL, "Traitorous Ali!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "No! I would never have suspected Traitorous Ali.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Well, there was that time he sold out his entire family for a sandpit and an umbrella.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "But I'm sure it took much more for him to betray us!")
        player(ChatAnim.NEUTRAL, "Actually he sold you out for...")
        exec { p, n -> h.varbit(p, n, 334, 16, 17) }
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Stop, I don't want to know. It hurts too much already. Find him and then kill him, but do it quietly. I don't want a fuss.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s31_menu3")
    }

    /** Planning a murder / Talking to Ali the Operator (transcript line 1076) */
    private fun s69() {
        label("s69")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Is the deed done?")
        player(ChatAnim.NEUTRAL, "I'm still working on it.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Well don't waste time talking to me. Get on with it.")
        goto("END")
    }

    /** Planning a murder / Talking to Ali the Barman (transcript line 1082) */
    private fun s70() {
        label("s70")
        player(ChatAnim.NEUTRAL, "Hello there.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Good day. Can I help you with anything?")
        goto("s70_menu1")
        label("s70_menu1")
        options(DialogueOption("s70_o2", "Yes, I'd like a drink please.", skipPlayer = true) { p, n -> h.show(p, n, "s70.o1086") }, DialogueOption("s70_o3", "What's going on in town?", skipPlayer = true) { p, n -> h.show(p, n, "s70.o1088") }, DialogueOption("s70_o4", "I'm looking for Traitorous Ali.", skipPlayer = true) { p, n -> h.show(p, n, "s70.o1090") }, DialogueOption("s70_o8", "I'm looking for Ali from Pollnivneach.", skipPlayer = true) { p, n -> h.show(p, n, "s70.o1104") }, DialogueOption("s70_o9", "The 'Asp and Snake'? What a strange name for a bar.", skipPlayer = true) { p, n -> h.show(p, n, "s70.o1106") }, title = "Select an Option")
        label("s70_o2")
        exec { p, n -> h.picked(p, n, "s70.o1086") }
        goto("s7_o2")
        label("s70_o3")
        exec { p, n -> h.picked(p, n, "s70.o1088") }
        goto("s7_o3")
        label("s70_o4")
        exec { p, n -> h.picked(p, n, "s70.o1090") }
        exec { p, n -> h.varbit(p, n, 321, 0, 1) }
        player(ChatAnim.NEUTRAL, "I'm looking for Traitorous Ali.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "He was just here! Look, he's even left his drink on the table by those barrels. Must have nipped out to go to the toilet.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "He might be gone a while though. The nearest outhouse is all the way over on Fossil Island.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Is there anything else I can help you with?")
        goto("s70_menu5")
        label("s70_menu5")
        options(DialogueOption("s70_o6", "No thanks, I'm ok.", skipPlayer = true) { p, n -> h.show(p, n, "s70.o1099") }, DialogueOption("s70_o7", "Yes, I'd like to talk about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s70.o1102") }, title = "Select an Option")
        label("s70_o6")
        exec { p, n -> h.picked(p, n, "s70.o1099") }
        player(ChatAnim.NEUTRAL, "No thanks, I'm ok. Thanks for your time.")
        goto("END")
        label("s70_o7")
        exec { p, n -> h.picked(p, n, "s70.o1102") }
        goto("s70_menu1")
        label("s70_o8")
        exec { p, n -> h.picked(p, n, "s70.o1104") }
        goto("s4_o25")
        label("s70_o9")
        exec { p, n -> h.picked(p, n, "s70.o1106") }
        goto("s7_o8")
    }

    /** Planning a murder / Talking to Ali the Hag (transcript line 1109) */
    private fun s71() {
        label("s71")
        player(ChatAnim.NEUTRAL, "Good day, Hag.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Good day to you too, Blockhead.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Hag"), "Now what do you want? A hex? A spot potion? Power, beauty, eternal youth, etcetera?")
        player(ChatAnim.NEUTRAL, "Actually I just want your help to, erm, remove someone. It's simple enough!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Ahh, I see. But I warn you, stranger - extinguishing the flame of life is simple, but people rarely wish to face the consequences, and I doubt you are any different.")
        player(ChatAnim.NEUTRAL, "Don't worry about the consequences - I need it carried out in a manner which would draw no suspicion to me.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Well now this is getting interesting. I'd recommend a poisoning. Who do you wish dead? I need to know so that I may tailor a poison to their specific needs.")
        player(ChatAnim.NEUTRAL, "'Traitorous Ali', please.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Traitorous Ali? Say no more! That wretch traded his grandmother's house for a jar of pickled aubergines! I believe he'll be easily gotten rid of...")
        player(ChatAnim.HALF_ASKING, "What payment do you require?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "None at all - I will extract much pleasure from his passing. Just bring me the ingredients I require.")
        player(ChatAnim.HALF_ASKING, "What do you need?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Ah, impatience! Traitorous Ali's time is indeed nigh. Firstly bring me some snake venom, which will act as the main toxin.")
        player(ChatAnim.HALF_ASKING, "Where would I get some snake poison?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Hag"), "From a snake perhaps?")
        player(ChatAnim.HALF_ASKING, "What I meant was how do I extract the poison from the snake?")
        exec { p, n -> h.varbit(p, n, 328, 0, 1) }
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Sheesh! You'd make a terrible hag. Just bring me a snake with teeth in its head - and don't even think of giving me that snake charmer's pet worm, it's about as dangerous as a rubber knife.")
        goto("END")
    }

    /** Planning a murder / Talking to Ali the Hag again (transcript line 1132) */
    private fun s72() {
        label("s72")
        player(ChatAnim.NEUTRAL, "Good day, Hag.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Good day to you too, Blockhead.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Hag"), "Have you got a snake yet?")
        player(ChatAnim.NEUTRAL, "No, I'm still working on that.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Well don't bother me again until you do!")
        goto("END")
    }

    /** Planning a murder / Charming a snake (transcript line 1140) */
    private fun s73() {
        label("s73")
        exec { p, n -> when { h.cond(p, n, "s73.c1141") -> loadLabel(p, "s73_c1"); h.cond(p, n, "s73.c1144") -> loadLabel(p, "s73_c2") } }
        goto("END")
        label("s73_c1")
        exec { p, n -> h.act(p, n, "s73.b1142") }
        line("Your snake charming skills are insufficient to pacify the creature.")
        goto("END")
        label("s73_c2")
        exec { p, n -> h.act(p, n, "s73.b1145") }
        line("You successfully charm and capture the snake!")
        goto("END")
    }

    /** Planning a murder / Talking to Ali the Hag with a Snake basket full (transcript line 1148) */
    private fun s74() {
        label("s74")
        player(ChatAnim.NEUTRAL, "Good day, Hag.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Good day to you too, Blockhead.")
        player(ChatAnim.HALF_ASKING, "I have the snake. What else do you need?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Ah yes, that snake will do nicely. Hello, you wriggly little cutie!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Who's a vindictive little beast? You are! You are!")
        player(ChatAnim.HALF_ASKING, "Erm, yes. Do you need anything else?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Now that I have the toxin I need something to hide its trace. Fresh camel dung should do the job.")
        player(ChatAnim.NEUTRAL, "What? That's disgusting.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Hag"), "Do you want the poison or not?")
        player(ChatAnim.NEUTRAL, "Fine, fine, I'll get some camel dung.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "And make that fresh camel dung! Nice and stinky. Now hand over that venomous little darling before it takes a bite out of you.")
        player(ChatAnim.NEUTRAL, "Oops! I almost forgot!")
        exec { p, n -> h.varbit(p, n, 334, 17, 18) }
        exec { p, n -> h.varbit(p, n, 328, 1, 2) }
        exec { p, n -> h.act(p, n, "s74.b1167") }
        line("You hand the basket with the charmed snake over to the old hag.")
        goto("END")
    }

    /** Planning a murder / Talking to Ali the Hag again (transcript line 1170) */
    private fun s75() {
        label("s75")
        player(ChatAnim.NEUTRAL, "Good day, Hag.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Good day to you too, Blockhead.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Hag"), "Do you have the camel dung yet?")
        player(ChatAnim.NEUTRAL, "No, I'm still working on that.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Well don't come back until you have it!")
        goto("END")
    }

    /** Planning a murder / Talking to Ali the Hag with Ughthanki dung (transcript line 1178) */
    private fun s76() {
        label("s76")
        player(ChatAnim.NEUTRAL, "Good day, Hag.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Good day to you too, Blockhead.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Here's your poison!")
        player(ChatAnim.NEUTRAL, "Wow, that was quick!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Actually I already had it brewing. I just needed the ingredients for another batch.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "You wouldn't believe the demand. It's been murder!")
        player(ChatAnim.NEUTRAL, "That's not even remotely funny.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Sorry, I've been dying to say that for ages.")
        player(ChatAnim.NEUTRAL, "Just stop. Thanks for the poison and good day to you.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Wait! Just remember, this poison isn't designed to be used on a weapon. In fact it's not a contact poison at all. You'll have to do more than just smear it on a blade!")
        player(ChatAnim.NEUTRAL, "Got it. Thanks again!")
        exec { p, n -> h.varbit(p, n, 334, 18, 22) }
        exec { p, n -> h.act(p, n, "s76.b1193") }
        line("You hand over your bucket of fresh camel dung and receive a vial of poison in return.")
        goto("END")
    }

    /** The end of Traitorous Ali / Talking to Ali the Hag (transcript line 1199) */
    private fun s78() {
        label("s78")
        player(ChatAnim.NEUTRAL, "Good day, Hag.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Good day to you too, Blockhead.")
        player(ChatAnim.HALF_ASKING, "I was wondering if I could have another batch of poison?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Hag"), "Why? Was the first batch not good enough?")
        exec { p, n -> when { h.cond(p, n, "s78.c1204") -> loadLabel(p, "s78_c1"); h.cond(p, n, "s78.c1208") -> loadLabel(p, "s78_c2") } }
        goto("END")
        label("s78_c1")
        player(ChatAnim.NEUTRAL, "Well no, I was just being greedy and wanted another batch for no good reason.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Well if that's the case, no! I have better things to be doing than continuously brewing poisons for people who have no use for it.")
        goto("END")
        label("s78_c2")
        player(ChatAnim.NEUTRAL, "I lost the first batch.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "What? How do you just lose a batch of the most potent poison in all of Gielinor? It's even more deadly than the jungle karambwan.")
        player(ChatAnim.NEUTRAL, "It's a long and not very interesting story.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Well alright, I'll give you another batch this once.")
        exec { p, n -> h.act(p, n, "s78.a1213") }
        goto("END")
    }

    /** The end of Traitorous Ali / Using the Hag's poison on the table (transcript line 1216) */
    private fun s79() {
        label("s79")
        exec { p, n -> h.varbit(p, n, 335, 0, 1) }
        exec { p, n -> h.varbit(p, n, 334, 22, 23) }
        exec { p, n -> h.act(p, n, "s79.m1223"); sendMessage(p, "You poison the drink.") }
        goto("END")
    }

    /** The end of Traitorous Ali / Using an item on the drink after poisoning it (transcript line 1226) */
    private fun s80() {
        label("s80")
        player(ChatAnim.NEUTRAL, "I've poisoned the drink. I'd better leave it alone now in case someone notices.")
        goto("END")
    }

    /** Reporting the deed / Talking to Ali the Hag (transcript line 1232) */
    private fun s82() {
        label("s82")
        player(ChatAnim.NEUTRAL, "Good day, Hag.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Good day to you too, Blockhead.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Hag"), "Have you good reason to disturb me again?")
        player(ChatAnim.NEUTRAL, "Nope!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "I warned you about needlessly bothering me. That's it! I'm turning you into a frog!")
        player(ChatAnim.NEUTRAL, "Ribbit, ribbit!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Hag"), "Don't taunt me, fool! Once I find a spare minute you'll be ribbiting on the other side of your face, you mark my words!")
        goto("END")
    }

    /** Reporting the deed / Talking to Ali the Operator (transcript line 1242) */
    private fun s83() {
        label("s83")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Is the deed done?")
        player(ChatAnim.NEUTRAL, "Almost, his drink is poisoned. As soon as he gets back, he'll be done for.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Excellent work! Now, go speak with our boss.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "He wants to discuss the future direction of the gang.")
        exec { p, n -> h.varbit(p, n, 334, 23, 24) }
        goto("END")
    }

    /** Meeting the leader / Talking to Ali the Operator (transcript line 1253) */
    private fun s85() {
        label("s85")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "What did the boss say?")
        player(ChatAnim.NEUTRAL, "I haven't spoken with him yet.")
        goto("END")
    }

    /** Meeting the leader / Talking to the Menaphite Leader (transcript line 1258) */
    private fun s86() {
        label("s86")
        player(ChatAnim.NEUTRAL, "Ali the Operator said you wanted to see me.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Leader"), "That's right. I have kept a close eye on your progress. I'm impressed.")
        player(ChatAnim.HALF_ASKING, "So what are your plans for the bandits?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Leader"), "The bandits? A mere nuisance, insignificant to my overall goal.")
        player(ChatAnim.HALF_ASKING, "Wait, if you're not warring with the bandits, what are you planning?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Leader"), "World domination! First Pollnivneach, then Al Kharid, then the whole of the desert!")
        player(ChatAnim.HALF_ASKING, "What?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Menaphite Leader"), "You do understand who we are, don't you?")
        player(ChatAnim.NEUTRAL, "Actually I thought you were a ragtag band of good-for- nothing thieves sucking the life out of this innocent town.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Leader"), "Silence! We are the descendants of assassins, the heirs of the revolutionaries who defeated the corrupt pharaoh and his brood!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Leader"), "For centuries we have wandered the desert, rebuilding the empire we were promised!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Menaphite Leader"), "Will you join us in our quest to defeat the thralls of Tumeken and reclaim our birthright?")
        exec { p, n -> when { h.cond(p, n, "s86.c1271") -> loadLabel(p, "s86_c2"); h.cond(p, n, "s86.c1274") -> loadLabel(p, "s86_c3"); else -> loadLabel(p, "s86_after1") } } // no condition met: on to the rest (the label below is a stage of its own)
        label("s86_c2")
        player(ChatAnim.NEUTRAL, "Sorry, I have this irrational hatred for megalomaniac, despotic zealots! Prepare to meet your maker, you big jerk!")
        goto("s86_after1")
        label("s86_c3")
        player(ChatAnim.HALF_ASKING, "Wait, your great-great-great-great-grandparents were the ones who killed Osmumten?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Menaphite Leader"), "Who?")
        player(ChatAnim.NEUTRAL, "You don't even know his name, and you claim to be the heirs to his empire? Come on.")
        player(ChatAnim.NEUTRAL, "You're just a bunch of petty tyrants looking for an excuse to hurt people.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Leader"), "Be careful what you say! We are loyal servants of the Devourer!")
        player(ChatAnim.NEUTRAL, "I hope so, because you're about to meet her in person. This is for Mehhar!")
        exec { p, n -> h.varbit(p, n, 322, 0, 1) }
        goto("s86_after1")
        label("s86_after1")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Leader"), "Fool! You'll never get to me. Guards protect me.")
        exec { p, n -> h.act(p, n, "s86.a1286") }
        goto("END")
    }

    /** Meeting the leader / Talking to a Menaphite Thug (transcript line 1289) */
    private fun s87() {
        label("s87")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "You treacherous jackal! Prepare to die!")
        exec { p, n -> h.act(p, n, "s87.a1291") }
        goto("END")
    }

    /** Meeting the leader / Talking to the Menaphite Leader again (transcript line 1294) */
    private fun s88() {
        label("s88")
        exec { p, n -> h.overhead(p, n, "Menaphite Leader", "Guards!") }
        exec { p, n -> h.overhead(p, n, "Tough Guy", "Grr!") }
        goto("END")
    }

    /** Meeting the leader / After defeating the Tough Guy (transcript line 1298) */
    private fun s89() {
        label("s89")
        exec { p, n -> h.varbit(p, n, 334, 24, 25) }
        exec { p, n -> h.varbit(p, n, 335, 1, 0) }
        exec { p, n -> h.varbit(p, n, 336, 0, 1) }
        exec { p, n -> h.overhead(p, n, "Menaphite Leader", "You haven't seen the last of me!") }
        exec { p, n -> h.act(p, n, "s89.a1309") }
        exec { p, n -> h.varbit(p, n, 336, 1, 0) }
        player(ChatAnim.HALF_ASKING, "No doubt I haven't seen the last of you... but what about Ali's nephew?")
        player(ChatAnim.NEUTRAL, "Maybe the villagers will feel more talkative now that I've rid them of these evil Menaphites. Who knows, they might even give me a reward!")
        goto("END")
    }

    /** Celebrating your victory / Talking to a Menaphite Thug (transcript line 1319) */
    private fun s91() {
        label("s91")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "You treacherous jackal! I should never have trusted you.")
        player(ChatAnim.NEUTRAL, "What can I say, you live and learn.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "I will avenge my master!")
        exec { p, n -> h.act(p, n, "s91.a1324") }
        goto("END")
    }

    /** Celebrating your victory / Talking to a Street urchin (transcript line 1327) */
    private fun s92() {
        label("s92")
        player(ChatAnim.NEUTRAL, "Hey there!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Hi! Do you want to go rob some more people? I could do with some more money.")
        player(ChatAnim.NEUTRAL, "I think I need to try a different tactic. Sorry, kid!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Well do you need any information then?")
        player(ChatAnim.NEUTRAL, "No thanks, I think I have a fair idea of what is going on in the town now.")
        goto("END")
    }

    /** Celebrating your victory / Talking to Ali the Mayor (transcript line 1335) */
    private fun s93() {
        label("s93")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "I don't know what we did to deserve your presence here, but I for one am filled with regret.")
        player(ChatAnim.HALF_ASKING, "Well that's some show of gratitude! Can't I even get a 'thank you' for ridding your town of one of the gangs?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Mayor"), "Do you understand the concept of consequences?")
        player(ChatAnim.HALF_ASKING, "Er, I think so?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Well, the consequences of your little piece of butchery are that the town is now even worse off. The bandits no longer have to waste time and energy fighting with the Menaphites and can direct all their attention")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "towards making us miserable. So for your efforts I thank you, but I wish no-one had asked for your help.")
        player(ChatAnim.NEUTRAL, "I'll set this town right before I leave, I promise.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Why do I wish that you hadn't said that? Your heavyhanded tactics scare me.")
        goto("END")
    }

    /** Celebrating your victory / Talking to a Bandit (transcript line 1346) */
    private fun s94() {
        label("s94")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "Welcome! Your actions surprise me.")
        player(ChatAnim.HALF_ASKING, "What do you mean?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "It was brilliant the way you got rid of the Menaphite leader.")
        player(ChatAnim.NEUTRAL, "Er... yes. Thank you.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Bandit"), "So will you run the rest of them out of town now?")
        player(ChatAnim.NEUTRAL, "I don't know.")
        goto("END")
    }

    /** Celebrating your victory / Talking to the Cowardly Bandit (transcript line 1356) */
    private fun s95() {
        label("s95")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Cowardly Bandit"), "Welcome. Our leader would be pleased to congratulate you on your disposal of the Menaphites who plagued this town.")
        goto("END")
    }

    /** Celebrating your victory / Talking to Ali the Operator (transcript line 1361) */
    private fun s96() {
        label("s96")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Why did you have to go and ruin everything? We had a beautiful future ahead of us, the town would have been ours!")
        goto("s96_menu1")
        label("s96_menu1")
        options(DialogueOption("s96_o2", "Maybe I wanted to make it MY town!", skipPlayer = true) { p, n -> h.show(p, n, "s96.o1364") }, DialogueOption("s96_o3", "Evil megalomaniacs set on destruction should be opposed.", skipPlayer = true) { p, n -> h.show(p, n, "s96.o1368") }, DialogueOption("s96_o4", "I'm sorry, I didn't mean to upset you. Can we still be friends?", skipPlayer = true) { p, n -> h.show(p, n, "s96.o1374") }, title = "Select an Option")
        label("s96_o2")
        exec { p, n -> h.picked(p, n, "s96.o1364") }
        player(ChatAnim.NEUTRAL, "Maybe I wanted to make it MY town!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "I see. I knew the hunger for power would get to you eventually.")
        goto("END")
        label("s96_o3")
        exec { p, n -> h.picked(p, n, "s96.o1368") }
        player(ChatAnim.NEUTRAL, "Evil megalomaniacs set on destruction should be opposed.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Really? I thought you were meant to follow those types blindly, with unquestioning loyalty.")
        player(ChatAnim.NEUTRAL, "Look, Gielinor is full of power mad evil-doers. I'm sure another will come along soon enough.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "No... it just wouldn't be the same. I think I'll just wallow in self pity for a while.")
        goto("END")
        label("s96_o4")
        exec { p, n -> h.picked(p, n, "s96.o1374") }
        player(ChatAnim.HALF_ASKING, "I'm sorry, I didn't mean to upset you. Can we still be friends?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "No, I think I'll just wallow in self pity for a while.")
        goto("END")
    }

    /** Celebrating your victory / Talking to a Villager (transcript line 1379) */
    private fun s97() {
        label("s97")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "You! You're the one that just made everything worse for us poor villagers!")
        player(ChatAnim.NEUTRAL, "What?! I just single-handedly took apart one of the gangs that was ruining your town!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "You adventurers! You never think, you just act. You think that by killing a powerful bad person, Gielinor will become a better place.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "It's not that simple, things never are. You've created a vacuum, and now all that power will go to whoever's strong enough to take it.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Villager"), "Who do you think is stronger? Our elderly mayor, or the leader of the bandits?")
        player(ChatAnim.HALF_ASKING, "Oops. Sorry, I was just trying to help. So are things really that much worse?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "Yes. Before your intervention the two gangs pretty much cancelled each other out. They spent most of their energy trying to kill each other.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "Now that the balance is lost, the Bandits reign unopposed! They no longer have to deal with the Menaphites and heap misery upon misery on us. You must finish the job that you have started.")
        player(ChatAnim.NEUTRAL, "You know, this adventuring lark is a lot more complicated than I thought!")
        exec { p, n -> h.varbit(p, n, 343, 0, 1) }
        exec { p, n -> h.varbit(p, n, 338, 0, 1) }
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "If you're prepared to change something you must also be prepared to deal with the consequences! Now hurry up and fix this mess you created!")
        goto("s97_menu1")
        label("s97_menu1")
        options(DialogueOption("s97_o2", "What do you mean by fix the mess I created?", skipPlayer = true) { p, n -> h.show(p, n, "s97.o1398") }, DialogueOption("s97_o3", "Ok I'll get to it.", skipPlayer = true) { p, n -> h.show(p, n, "s97.o1404") }, title = "Select an Option")
        label("s97_o2")
        exec { p, n -> h.picked(p, n, "s97.o1398") }
        player(ChatAnim.HALF_ASKING, "What do you mean by fix the mess I created?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Villager"), "Do I have to spell it out to you?")
        player(ChatAnim.HALF_ASKING, "Would you please?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "Just run the bandits out of town. Incidentally, I spotted their leader to the north-west just a few minutes ago.")
        goto("END")
        label("s97_o3")
        exec { p, n -> h.picked(p, n, "s97.o1404") }
        player(ChatAnim.NEUTRAL, "Okay, I'll get to it.")
        goto("END")
    }

    /** Running the Bandits out of town / Talking to a Bandit (transcript line 1409) */
    private fun s99() {
        label("s99")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "Welcome! Our leader wants to congratulate you on your swift disposal of the Menaphites who plagued this town.")
        goto("END")
    }

    /** Running the Bandits out of town / Talking to the Bandit Leader (transcript line 1414) */
    private fun s100() {
        label("s100")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Come here my friend, so I may embrace you. You have done us a great turn by disposing of those Menaphites.")
        player(ChatAnim.NEUTRAL, "Don't jump to conclusions, I didn't do it for you.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Regardless, I am still very grateful. Now I have the town at my mercy.")
        player(ChatAnim.NEUTRAL, "That's what I'm here to talk to you about.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Do you want a reward? A fee? I will not begrudge you that.")
        player(ChatAnim.NEUTRAL, "No, I'm here to give you an ultimatum: either leave the town of your own free will or I will make you.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Bandit Leader"), "How the worm has turned. This no-name adventurer who was robbing, looting and poisoning not too long ago is now taking the moral high ground! Or are you trying to keep the whole town for yourself?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Pollnivneach is mine. You won't run me out without a fight. If you want us gone, you must defeat our strongest warrior in battle.")
        exec { p, n -> h.varbit(p, n, 323, 0, 1) }
        player(ChatAnim.NEUTRAL, "Start packing your bags!")
        exec { p, n -> h.act(p, n, "s100.a1428") }
        exec { p, n -> h.overhead(p, n, "Bandit champion", "Grrr") }
        goto("END")
    }

    /** Running the Bandits out of town / Talking to the Bandit Leader again (transcript line 1431) */
    private fun s101() {
        label("s101")
        exec { p, n -> h.act(p, n, "s101.a1432") }
        exec { p, n -> h.overhead(p, n, "Bandit Leader", "Ali, come here!") }
        exec { p, n -> h.overhead(p, n, "Bandit champion", "Grrr") }
        goto("END")
    }

    /** Running the Bandits out of town / Upon defeating the Bandit champion (transcript line 1436) */
    private fun s102() {
        label("s102")
        exec { p, n -> h.varbit(p, n, 334, 25, 26) }
        exec { p, n -> h.varbit(p, n, 344, 0, 1) }
        exec { p, n -> h.varbit(p, n, 14604, 0, 2) }
        player(ChatAnim.NEUTRAL, "I have defeated your champion, now get out of town.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Adventurer... I have underestimated you. Perhaps we can come to an agreement. How about I work for you? Think of the riches you would make.")
        player(ChatAnim.HALF_ASKING, "Don't try my patience. Tell me where Ali is, and then get out of here?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Bandit Leader"), "Ali? Which Ali?")
        player(ChatAnim.NEUTRAL, "Ali Morrisane's nephew! I know you gangs had something to do with his disappearance, so tell me where he is!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Ali Morrisane?! You fool. You've been had!")
        player(ChatAnim.HALF_ASKING, "What do you mean?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Go have a chat with these precious townspeople of yours. You'll soon learn the truth.")
        player(ChatAnim.NEUTRAL, "I'll go talk to a villager now, just to prove you wrong. Now get out of here before I really get angry with you!")
        goto("END")
    }

    /** Finishing up / Talking to the Bandit Leader (transcript line 1460) */
    private fun s104() {
        label("s104")
        player(ChatAnim.HALF_ASKING, "I told you to clear off! Why are you still here?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Adventurer... I have underestimated you. Perhaps we can come to an agreement. How about I work for you? Think of the riches you would make.")
        player(ChatAnim.NEUTRAL, "Don't try my patience. Get out of here, and never return to this town again!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Ha! You fancy yourself the people's champion, do you? You are so naive. You don't even realise you've been tricked!")
        player(ChatAnim.HALF_ASKING, "What do you mean?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit Leader"), "Go have a chat with these precious townspeople of yours. You'll soon see.")
        player(ChatAnim.NEUTRAL, "I'll go talk to a villager now, just to prove you wrong. Now get out of here before I really get angry with you.")
        goto("END")
    }

    /** Finishing up / Talking to a Bandit (transcript line 1470) */
    private fun s105() {
        label("s105")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "You dog! You killed our champion and for that you will die!")
        exec { p, n -> h.act(p, n, "s105.a1472") }
        goto("END")
    }

    /** Finishing up / Talking to the Cowardly Bandit (transcript line 1475) */
    private fun s106() {
        label("s106")
        npc(ChatAnim.NEUTRAL, h.head(this, "Cowardly Bandit"), "You dog! You killed our champion and for that I hope you die a slow and painful death.")
        player(ChatAnim.HALF_ASKING, "What was that? Are you looking for a fight?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Cowardly Bandit"), "Me? No, no, I was just, er, complimenting your, that is - don't kill me, please!")
        player(ChatAnim.NEUTRAL, "I wouldn't waste my time.")
        goto("END")
    }

    /** Finishing up / Talking to a Villager (transcript line 1482) */
    private fun s107() {
        label("s107")
        player(ChatAnim.HALF_ASKING, "Now are you satisfied?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "Oh, it's you again!")
        player(ChatAnim.HALF_ASKING, "I have delivered you from two evil tyrants. Where's my thank you?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "Thank you? For what? You come into our town. You rob, mug, burgle and kill and then expect respect and gratitude? Look, if it's praise and thanks you're looking for, talk to the mayor.")
        exec { p, n -> h.varbit(p, n, 343, 1, 2) }
        exec { p, n -> h.varbit(p, n, 344, 1, 0) }
        exec { p, n -> h.varbit(p, n, 14604, 2, 0) }
        player(ChatAnim.NEUTRAL, "I wonder why I bother sometimes! This place has been nothing but trouble and I still haven't found Ali's nephew.")
        goto("END")
    }

    /** Finishing up / Talking to Ali the Mayor (transcript line 1499) */
    private fun s108() {
        label("s108")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "My thanks, adventurer. Your methods and motives may be questionable, but none can argue that you have delivered our little town from the wicked gangs who plagued it. I think things will change around here, now")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "that our problems are at a manageable size.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "The least that I can do for you is answer your questions about the whereabouts of Ali Morrisane's nephew. He always was a mischievous young man, full of harebrained schemes.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "He dreamed of being the greatest salesman in all of Gielinor! Unfortunately, he was a little too good.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "He angered a number of people by coercing them into buying things they didn't really want. Completely within the law, of course, but the law could only protect young Ali for so long.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Once he angered the Menaphites and the bandits, I knew I could no longer protect him.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Under cover of darkness I smuggled him out of the town, and he's been gone ever since.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "I can assure you, however, that he is safe and well - and now that you have effectively ended the threat posed by the gangs, he can continue his business elsewhere. Last I heard he planned to open some kind")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "of trade network with forty of his friends. A 'treasure trove', he claims. I'll believe it when I see it.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "I hope that helps you in your quest. If you speak to Ali Morrisane, do tell him that I wholeheartedly apologise for the way he - er, his family - has been treated.")
        exec { p, n -> h.varbit(p, n, 334, 26, 27) }
        exec { p, n -> h.varbit(p, n, 338, 1, 0) }
        player(ChatAnim.NEUTRAL, "I think I may be able to help with one other thing. I heard that your house was burgled recently. If you're interested in recovering the goods, you ought to have a word with Ali the Operator.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Mayor"), "Now, how would a passing adventurer know where to find my missing jewels?")
        player(ChatAnim.NEUTRAL, "Er, let's just put it down to adventurer's intuition.")
        goto("END")
    }

    /** Reporting back to Ali Morrisane / Talking to Ali the Mayor (transcript line 1526) */
    private fun s110() {
        label("s110")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Mayor"), "Thank you once again. Have you spoken to Ali Morrisane yet?")
        player(ChatAnim.NEUTRAL, "No not yet.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Perhaps you should! I'm sure he's keen to hear word of his nephew.")
        goto("END")
    }

    /** Reporting back to Ali Morrisane / Talking to Ali the Barman (transcript line 1532) */
    private fun s111() {
        label("s111")
        player(ChatAnim.NEUTRAL, "Hello there.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Good day. Can I help you with anything?")
        exec { p, n -> h.varbit(p, n, 341, 0, 1) }
        goto("s111_menu1")
        label("s111_menu1")
        options(DialogueOption("s111_o2", "Yes, I'd like a drink please.", skipPlayer = true) { p, n -> h.show(p, n, "s111.o1539") }, DialogueOption("s111_o3", "What's going on in town?", skipPlayer = true) { p, n -> h.show(p, n, "s111.o1541") }, DialogueOption("s111_o4", "The 'Asp and Snake'? What a strange name for a bar.", skipPlayer = true) { p, n -> h.show(p, n, "s111.o1547") }, DialogueOption("s111_o5", "Could you tell Traitorous Ali that someone has poisoned his drink?", skipPlayer = true) { p, n -> h.show(p, n, "s111.o1553") }, title = "Select an Option")
        label("s111_o2")
        exec { p, n -> h.picked(p, n, "s111.o1539") }
        exec { p, n -> h.act(p, n, "s111.a1540") }
        goto("END")
        label("s111_o3")
        exec { p, n -> h.picked(p, n, "s111.o1541") }
        player(ChatAnim.HALF_ASKING, "What's going on in town?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Well since you gave the two gangs a good kicking, business has really taken off! Both gangs are spending all their gold here drowning their sorrows.")
        player(ChatAnim.HALF_ASKING, "That's great! So do I get a cut of the profits?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Get out of here, you cheeky rascal. A cut of my profits? As if!")
        goto("END")
        label("s111_o4")
        exec { p, n -> h.picked(p, n, "s111.o1547") }
        player(ChatAnim.NEUTRAL, "The 'Asp and Snake'? What a strange name for a bar.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Maybe around these parts. Were you expecting it to have 'Ali' in the name?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "I did think about calling it 'Ali's', but then it'd get confused with the Camel Shop, the Kebab House, the Mayor's residence...")
        player(ChatAnim.NEUTRAL, "Yes, I get your point. It's a perfectly fine name.")
        goto("s111_menu1")
        label("s111_o5")
        exec { p, n -> h.picked(p, n, "s111.o1553") }
        player(ChatAnim.HALF_ASKING, "Could you tell Traitorous Ali that someone has poisoned his drink?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "What?! Poisoned drinks, in my bar?! My reputation would be destroyed if someone died here. Thank you adventurer.")
        player(ChatAnim.NEUTRAL, "No problem at all.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Here, have a beer - it's on the house.")
        goto("s111_menu6")
        label("s111_menu6")
        options(DialogueOption("s111_o7", "Thanks!", skipPlayer = true) { p, n -> h.show(p, n, "s111.o1559") }, DialogueOption("s111_o8", "Thanks but no thanks, I don't drink.", skipPlayer = true) { p, n -> h.show(p, n, "s111.o1565") }, DialogueOption("s111_o9", "Yuck! I don't like beer.", skipPlayer = true) { p, n -> h.show(p, n, "s111.o1573") }, title = "Select an Option")
        label("s111_o7")
        exec { p, n -> h.picked(p, n, "s111.o1559") }
        exec { p, n -> h.varbit(p, n, 341, 1, 2) }
        exec { p, n -> h.act(p, n, "s111.b1563") }
        line("Ali the barman gives you a beer.")
        goto("END")
        label("s111_o8")
        exec { p, n -> h.picked(p, n, "s111.o1565") }
        player(ChatAnim.NEUTRAL, "Thanks but no thanks, I don't drink.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Don't say that around here too loud please, it may catch and then I'd be out of business.")
        player(ChatAnim.NEUTRAL, "You could always open up a non alcoholic fruit juice bar. You'd have less problems with drunken customers")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "You might be onto something there, but then what would I do with the drunken sailor?")
        player(ChatAnim.HALF_ASKING, "Who?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Drunken Ali. Oh never mind it's a long story.")
        goto("END")
        label("s111_o9")
        exec { p, n -> h.picked(p, n, "s111.o1573") }
        player(ChatAnim.NEUTRAL, "Yuck! I don't like beer.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Barman"), "Fine, suit yourself. There's no need to insult me.")
        goto("END")
    }

    /** Reporting back to Ali Morrisane / Talking to Ali the Barman again (transcript line 1578) */
    private fun s112() {
        label("s112")
        player(ChatAnim.NEUTRAL, "Hello there.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Barman"), "Good day. Can I help you with anything?")
        goto("s112_menu1")
        label("s112_menu1")
        options(DialogueOption("s112_o2", "Yes, I'd like a drink please.", skipPlayer = true) { p, n -> h.show(p, n, "s112.o1582") }, DialogueOption("s112_o3", "What's going on in town?", skipPlayer = true) { p, n -> h.show(p, n, "s112.o1584") }, DialogueOption("s112_o4", "The 'Asp and Snake'? What a strange name for a bar.", skipPlayer = true) { p, n -> h.show(p, n, "s112.o1586") }, title = "Select an Option")
        label("s112_o2")
        exec { p, n -> h.picked(p, n, "s112.o1582") }
        goto("s7_o2")
        label("s112_o3")
        exec { p, n -> h.picked(p, n, "s112.o1584") }
        goto("s7_o3")
        label("s112_o4")
        exec { p, n -> h.picked(p, n, "s112.o1586") }
        goto("s7_o8")
    }

    /** Reporting back to Ali Morrisane / Talking to Ali the Camel Man (transcript line 1590) */
    private fun s113() {
        label("s113")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Hello! Welcome back to my discount camel store. How are those camels getting along?")
        player(ChatAnim.NEUTRAL, "Hey Ali!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Hello adventurer.")
        player(ChatAnim.HALF_ASKING, "Any news?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Not much really, I just want to thank you for what you have done for this town. I might even stick around now that business is better!")
        player(ChatAnim.HALF_ASKING, "Any grand plans?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Camel Man"), "Well I've been debating whether I should diversify into camel rental, too. Although I do have all these cages lying around... do you think there's a market for discount jackals?")
        player(ChatAnim.NEUTRAL, "Maybe! Best of luck, in any case.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Camel Man"), "Thank you.")
        goto("END")
    }

    /** Reporting back to Ali Morrisane / Talking to Ali Morrisane (transcript line 1602) */
    private fun s114() {
        label("s114")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali Morrisane"), "Hello again my friend. I have heard nothing from my troublesome nephew. Have you any news of his whereabouts?")
        player(ChatAnim.NEUTRAL, "Indeed I do. I was able to eventually learn of his fortunes, although it was a little bit more challenging than I originally thought.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Well then please, tell me what has become of him. Nothing bad I hope.")
        player(ChatAnim.NEUTRAL, "I was able to discover that he is quite the salesman. Perhaps too good. He has roughly forty people working under him.")
        player(ChatAnim.NEUTRAL, "Unfortunately a number of people didn't approve of his sales techniques and as a result he is in hiding.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "You make an old man very happy. I'm so proud of young Baba.")
        player(ChatAnim.NEUTRAL, "But he's considered a thief!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Yes, by people with too much money and not enough sense. All willingly parted with their money and received what they purchased.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Well, it seems I still am in need of an assistant...")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "..but take the reward anyway.")
        exec { p, n -> h.varbit(p, n, 331, 0, 1) }
        exec { p, n -> h.act(p, n, "s114.b1616") }
        line("Ali Morrisane gives you 500 coins.")
        player(ChatAnim.NEUTRAL, "I've just been thinking Ali, there seems to be a few parallels between yourself and your nephew. Both of you are unscrupulous salesmen, both of you come from the same town and both of you no longer trade there.")
        player(ChatAnim.HALF_ASKING, "Were you sent into exile too?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "I have my reasons.")
        player(ChatAnim.NEUTRAL, "No, now hang on, this seems to me like one of the strangest quests I have ever been involved with. I do not believe that a businessman like you would not know of a competitor, particularly a competitor as talented as")
        player(ChatAnim.NEUTRAL, "your nephew.")
        player(ChatAnim.NEUTRAL, "So what was your motive to get me to visit Pollnivneach? Was it concern for the towns people? Hmm. I don't think so, I'd say you would probably sell your grandmother if you could get a good price for")
        player(ChatAnim.HALF_ASKING, "her. What was the reason?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "My my, you surprise me, you're not as dumb as you look.")
        player(ChatAnim.NEUTRAL, "Surely you didn't do all this to sell me a fake beard and headpiece.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali Morrisane"), "Ah, once again you underestimate me. I sold you far more than that.")
        player(ChatAnim.NEUTRAL, "Really? Well I did buy some other odds and ends off you.... no hang on! I get it now, you're in league with Ali the Camel seller, the Kebab seller and the mayor aren't you.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali Morrisane"), "I like the word 'tourism'. Did you not enjoy your stay in Pollnivneach? Was there not action, intrigue and fun to be had, and did you not notice all the other tourists there too?")
        player(ChatAnim.NEUTRAL, "I must apologise for ever doubting you. You really are the greatest salesman in all of Gielinor.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali Morrisane"), "Now that we both agree on that, may I show you my wares?")
        goto("s114_menu1")
        label("s114_menu1")
        options(DialogueOption("s114_o2", "No, I'm really too busy.", skipPlayer = true) { p, n -> h.show(p, n, "s114.o1632") }, DialogueOption("s114_o3", "Okay.", skipPlayer = true) { p, n -> h.show(p, n, "s114.o1641") }, title = "Select an Option")
        label("s114_o2")
        exec { p, n -> h.picked(p, n, "s114.o1632") }
        exec { p, n -> h.varbit(p, n, 334, 27, 28) }
        exec { p, n -> h.varbit(p, n, 14604, 0, 1) }
        exec { p, n -> h.act(p, n, "s114.a1640") }
        goto("END")
        label("s114_o3")
        exec { p, n -> h.picked(p, n, "s114.o1641") }
        exec { p, n -> h.act(p, n, "s114.a1642") }
        goto("END")
    }

    /** NPC Ali_the_Operator / Standard dialogue (transcript line 1649) */
    private fun s116() {
        label("s116")
        player(ChatAnim.NEUTRAL, "Hello good sir.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "What do you want?")
        player(ChatAnim.NEUTRAL, "I'm new in town and wanted to get to know the locals.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "What do you want to know?")
        goto("s116_menu1")
        label("s116_menu1")
        options(DialogueOption("s116_o2", "Tell me about yourself.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1655") }, DialogueOption("s116_o6", "Tell me about the other people in the town.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1666") }, DialogueOption("s116_o10", "I'm looking for Ali.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1675") }, title = "Select an Option")
        label("s116_o2")
        exec { p, n -> h.picked(p, n, "s116.o1655") }
        player(ChatAnim.NEUTRAL, "Tell me about yourself.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "That information is available on a need to know basis and right now, you don't need to know.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s116_menu3")
        label("s116_menu3")
        options(DialogueOption("s116_o4", "Yes I'd like to ask you about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1660") }, DialogueOption("s116_o5", "No thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1663") }, title = "Select an Option")
        label("s116_o4")
        exec { p, n -> h.picked(p, n, "s116.o1660") }
        player(ChatAnim.NEUTRAL, "Yes I'd like to ask you about something else.")
        goto("s116_menu1")
        label("s116_o5")
        exec { p, n -> h.picked(p, n, "s116.o1663") }
        player(ChatAnim.NEUTRAL, "No thanks.")
        goto("END")
        label("s116_o6")
        exec { p, n -> h.picked(p, n, "s116.o1666") }
        player(ChatAnim.NEUTRAL, "Tell me about the other people in the town.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Sheep, ready for the slau... hang on. I shouldn't be telling you that. Just forget I said anything.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s116_menu7")
        label("s116_menu7")
        options(DialogueOption("s116_o8", "Yes I'd like to ask you about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1671") }, DialogueOption("s116_o9", "No thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1673") }, title = "Select an Option")
        label("s116_o8")
        exec { p, n -> h.picked(p, n, "s116.o1671") }
        goto("s31_o4")
        label("s116_o9")
        exec { p, n -> h.picked(p, n, "s116.o1673") }
        goto("s6_o9")
        label("s116_o10")
        exec { p, n -> h.picked(p, n, "s116.o1675") }
        player(ChatAnim.NEUTRAL, "I'm looking for Ali.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "You will have to be a lot more specific if you want help finding him. Everyone here is called Ali.")
        player(ChatAnim.NEUTRAL, "I've discovered that. Well he has an uncle called Ali Morrisane, a market vendor in Al Kharid and that's all I really know about him.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Operator"), "Say no more. I too am looking for him. The little tyke robbed me too, if we work together perhaps we can catch him and teach him a lesson.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Ali the Operator"), "Can I help you with anything else?")
        goto("s116_menu11")
        label("s116_menu11")
        options(DialogueOption("s116_o12", "Yes I'd like to ask you about something else.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1682") }, DialogueOption("s116_o13", "No thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s116.o1684") }, title = "Select an Option")
        label("s116_o12")
        exec { p, n -> h.picked(p, n, "s116.o1682") }
        goto("s31_o4")
        label("s116_o13")
        exec { p, n -> h.picked(p, n, "s116.o1684") }
        goto("s6_o9")
    }

    /** NPC Ali_the_Mayor / Standard dialogue before The Feud (transcript line 1690) */
    private fun s118() {
        label("s118")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "Welcome, adventurer, to the town of Pollnivneach, the gateway to Menaphos and Al Kharid. My name is Ali and I'm the mayor of this town. I hope you enjoy your stay here.")
        player(ChatAnim.NEUTRAL, "Thank you. That is one of the warmest welcomes I've ever had! People generally treat travelling adventurers with suspicion.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "All are welcome here. Now more than ever I suppose.")
        player(ChatAnim.HALF_ASKING, "What do you mean by that?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Ali the Mayor"), "There's trouble in town, and a lot of villagers have left as a result. Things are looking dire.")
        goto("END")
    }

    /** NPC Ali_the_Mayor / After The Feud (transcript line 1698) */
    private fun s119() {
        label("s119")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Hakeem the Mayor"), "Thank you once again. Have you spoken to Ali Morrisane yet?")
        player(ChatAnim.NEUTRAL, "Yes, I spoke to him already. He really had me going with his little 'tourism' trick!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Hakeem the Mayor"), "Well, not to be immodest, but it was all my idea.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Hakeem the Mayor"), "Our little town needed help, and I knew it'd take the greatest salesman in Gielinor to attract an adventurer strong enough to help us out.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Hakeem the Mayor"), "In any case, I have my mayoral duties to attend to. I have lots of new citizens to register!")
        goto("END")
    }

    /** NPC Menaphite_Thug / Before The Feud (transcript line 1710) */
    private fun s121() {
        label("s121")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Menaphite Thug"), "What do you want?")
        player(ChatAnim.NEUTRAL, "Nothing really, I'm new to town and wanted to get to know the locals.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "I'm too busy for chitchat. Come back if you have some business to discuss with us.")
        goto("END")
    }

    /** NPC Menaphite_Thug / After The Feud (transcript line 1717) */
    private fun s122() {
        label("s122")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "You treacherous jackal! I should never have trusted you.")
        player(ChatAnim.NEUTRAL, "What can I say, you live an learn")
        exec { p, n -> h.act(p, n, "s122.a1721") }
        npc(ChatAnim.NEUTRAL, h.head(this, "Menaphite Thug"), "I will avenge my master!")
        goto("END")
    }

    /** NPC Bandit_(Pollnivneach) / Before any quest progression (transcript line 1729) */
    private fun s124() {
        label("s124")
        player(ChatAnim.NEUTRAL, "Hello.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Bandit"), "What do you want?")
        player(ChatAnim.NEUTRAL, "Nothing really, I'm new to town and wanted to get to know the locals.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "I'm too busy for chitchat. Come back if you have some business to discuss with us.")
        goto("END")
    }

    /** NPC Bandit_(Pollnivneach) / After killing the Bandit Champion during The Feud quest (transcript line 1736) */
    private fun s125() {
        label("s125")
        npc(ChatAnim.NEUTRAL, h.head(this, "Bandit"), "You dog! You killed our champion and for that you will die!")
        goto("END")
    }

    /** NPC Street_urchin / Before The Feud (transcript line 1744) */
    private fun s127() {
        label("s127")
        player(ChatAnim.NEUTRAL, "Hello there little fellow.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "I'm not little and if you say that again I'll gut you.")
        player(ChatAnim.NEUTRAL, "Easy there, I didn't mean to offend.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "I'll let you off this once. Well what do you want? Information?")
        player(ChatAnim.NEUTRAL, "Yes, tell me about...")
        goto("s127_menu1")
        label("s127_menu1")
        options(DialogueOption("s127_o2", "The Menaphites", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1751") }, DialogueOption("s127_o11", "The bandits", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1773") }, DialogueOption("s127_o12", "The Mayor", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1778") }, DialogueOption("s127_o13", "The town", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1784") }, title = "Select an option")
        label("s127_o2")
        exec { p, n -> h.picked(p, n, "s127.o1751") }
        player(ChatAnim.NEUTRAL, "Tell me about the Menaphites.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "They're a bad bunch, always starting fights down in the Asp and Snake. Word on the street is that they're led by some deranged priest. Nobody's ever seen them though - they do all their deals through Ali 'the")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Operator'. I reckon they're up to something, but they're such a close knit group that little ever slips out.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s127_menu3")
        label("s127_menu3")
        options(DialogueOption("s127_o4", "Yes tell me about...", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1757") }, DialogueOption("s127_o10", "No thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1768") }, title = "Select an option")
        label("s127_o4")
        exec { p, n -> h.picked(p, n, "s127.o1757") }
        player(ChatAnim.NEUTRAL, "Yes, tell me about...")
        goto("s127_menu5")
        label("s127_menu5")
        options(DialogueOption("s127_o6", "The Menaphites", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1760") }, DialogueOption("s127_o7", "The bandits", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1762") }, DialogueOption("s127_o8", "The Mayor", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1764") }, DialogueOption("s127_o9", "The town", skipPlayer = true) { p, n -> h.show(p, n, "s127.o1766") }, title = "Select an option")
        label("s127_o6")
        exec { p, n -> h.picked(p, n, "s127.o1760") }
        goto("s6_o4")
        label("s127_o7")
        exec { p, n -> h.picked(p, n, "s127.o1762") }
        goto("s6_o5")
        label("s127_o8")
        exec { p, n -> h.picked(p, n, "s127.o1764") }
        goto("s6_o6")
        label("s127_o9")
        exec { p, n -> h.picked(p, n, "s127.o1766") }
        goto("s6_o8")
        label("s127_o10")
        exec { p, n -> h.picked(p, n, "s127.o1768") }
        player(ChatAnim.NEUTRAL, "No thanks.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Come back if you need any info about anything in the town.")
        player(ChatAnim.NEUTRAL, "I will do thanks.")
        goto("END")
        label("s127_o11")
        exec { p, n -> h.picked(p, n, "s127.o1773") }
        player(ChatAnim.NEUTRAL, "Tell me about the bandits.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "There's not much to say, really. They're just a group of local thugs led by the biggest and strongest amongst them. If they have any other plans, I don't know about it.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
        label("s127_o12")
        exec { p, n -> h.picked(p, n, "s127.o1778") }
        player(ChatAnim.NEUTRAL, "Tell me about the Mayor.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "The mayor is a spineless coward! He never stands up to anybody. That's why the Menaphites are so strong now! He let them stay, and then they started causing trouble. When he realised his mistake, he hired a band")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "of local thugs to drive them out, but they saw how weak he was and turned on us too. Now we've got bandits and Menaphites, and the mayor isn't doing anything!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
        label("s127_o13")
        exec { p, n -> h.picked(p, n, "s127.o1784") }
        player(ChatAnim.NEUTRAL, "Tell me about the town.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "It's boring! We're not as big as Menaphos or as powerful as Al Kharid, and we've got a really nasty crime problem. It's no wonder so many grown-ups have left.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Do you need any other information?")
        goto("s6_menu1")
    }

    /** NPC Street_urchin / After The Feud (transcript line 1790) */
    private fun s128() {
        label("s128")
        player(ChatAnim.NEUTRAL, "Hey there!")
        exec { p, n -> when { h.cond(p, n, "s128.c1792") -> loadLabel(p, "s128_c1"); h.cond(p, n, "s128.c1818") -> loadLabel(p, "s128_c6") } }
        goto("END")
        label("s128_c1")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Did you see the way I distracted that guy? Man, I'm one smooth operator!")
        player(ChatAnim.NEUTRAL, "You did good, kid.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "So where's my money?")
        goto("s128_menu3")
        label("s128_menu3")
        options(DialogueOption("s128_o4", "What money?", skipPlayer = true) { p, n -> h.show(p, n, "s128.o1797") }, DialogueOption("s128_o5", "Here you go, thanks.", skipPlayer = true) { p, n -> h.show(p, n, "s128.o1806") }, title = "Select an option")
        label("s128_o4")
        exec { p, n -> h.picked(p, n, "s128.o1797") }
        player(ChatAnim.HALF_ASKING, "What money?")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Don't play stupid with me, I'm better at it. Where's my money?")
        player(ChatAnim.NEUTRAL, "Oh, that money! I don't think you deserve it!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Liar, thief!")
        player(ChatAnim.NEUTRAL, "How observant of you!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Give me my money!")
        player(ChatAnim.NEUTRAL, "Make me!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "You'll be sorry!")
        goto("s128_after2")
        label("s128_o5")
        exec { p, n -> h.picked(p, n, "s128.o1806") }
        goto("s128_after2")
        label("s128_after2")
        player(ChatAnim.NEUTRAL, "Here you go, thanks.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Thanks " + h.sir(player) + ", I didn't think you would hold up your side of the deal. There's not much honour amongst thieves, you know.")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Well do you need any other information then?")
        goto("END")
        label("s128_c6")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Thief! Thief!")
        player(ChatAnim.NEUTRAL, "Shut up! Don't cause any more trouble or you'll regret it.")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Give me double and I'll be quiet!")
        exec { p, n -> when { h.cond(p, n, "s128.c1822") -> loadLabel(p, "s128_c7"); h.cond(p, n, "s128.c1826") -> loadLabel(p, "s128_c8") } }
        goto("END")
        label("s128_c7")
        exec { p, n -> h.act(p, n, "s128.a1823") }
        player(ChatAnim.NEUTRAL, "Okay, here you go - you thief.")
        goto("END")
        label("s128_c8")
        goto("END")
    }

    /** NPC Street_urchin / After The Feud / After paying the street urchin (transcript line 1829) */
    private fun s129() {
        label("s129")
        player(ChatAnim.NEUTRAL, "Hey there!")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Hi! Do you want to go rob some more people? I could do with some more money.")
        exec { p, n -> when { h.cond(p, n, "s129.c1832") -> loadLabel(p, "s129_c1"); h.cond(p, n, "s129.c1835") -> loadLabel(p, "s129_c2") } }
        goto("END")
        label("s129_c1")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "There doesn't seem to be anyone around to rob at the moment. Perhaps we can try again later.")
        goto("END")
        label("s129_c2")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "{{overhead|Hey you, camel features! Come here.}}")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "{{overhead|I know your game guttersnipe.}}")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "{{overhead|???}}")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "{{overhead|You won't fool anyone with that trick again.}}")
        player(ChatAnim.NEUTRAL, "I think I need to try a different tactic. Sorry, kid!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Well do you need any information then?")
        player(ChatAnim.NEUTRAL, "No thanks, I think I have a fair idea of what is going on in the town now.")
        goto("END")
    }

    /** NPC Street_urchin / After The Feud / After failing to distract again (transcript line 1845) */
    private fun s130() {
        label("s130")
        npc(ChatAnim.NEUTRAL, h.head(this, "Street urchin"), "Hi! Do you want to go rob some more people? I could do with some more money.")
        player(ChatAnim.NEUTRAL, "I think I need to try a different tactic. Sorry, kid!")
        npc(ChatAnim.HALF_ASKING, h.head(this, "Street urchin"), "Well do you need any information then?")
        player(ChatAnim.NEUTRAL, "No thanks, I think I have a fair idea of what is going on in the town now.")
        goto("END")
    }

    /** NPC Villager / Random (transcript line 1853) */
    private fun s132() {
        label("s132")
        goto("s132_menu1")
        label("s132_menu1")
        exec { p, _ -> loadLabel(p, listOf("s132_r2", "s132_r3").random()) }
        label("s132_r2")
        player(ChatAnim.HALF_ASKING, "Hello, how's it going?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "Argh! Don't rob me!")
        player(ChatAnim.HALF_ASKING, "What are you talking about?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "Sorry, I thought you were a bandit.")
        player(ChatAnim.NEUTRAL, "There are a lot of them around here...")
        goto("END")
        label("s132_r3")
        player(ChatAnim.HALF_ASKING, "Hello, how's it going?")
        npc(ChatAnim.NEUTRAL, h.head(this, "Villager"), "Perhaps it's time to elect a new mayor...")
        goto("END")
    }

}
