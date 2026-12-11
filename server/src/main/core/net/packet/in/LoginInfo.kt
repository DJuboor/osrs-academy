package core.net.packet.`in`

import core.cache.crypto.ISAACCipher
import core.cache.crypto.ISAACPair

class LoginInfo(
    var showAds: Boolean, //Unused
    var windowMode : Int,
    var screenWidth: Int,
    var screenHeight: Int,
    var displayMode: Int,
    var adAffiliateId: Int, //Unused
    var settingsHash: Int,
    var currentPacketCount: Int,
    var username: String,
    var password: String,
    var isaacPair: ISAACPair,
    var opcode: Int,
    var crcSums: IntArray
) {
    /** academy: the login came from the mobile client (Login.mobile). */
    var mobile = false
    /** academy: the client's login secret (Login.secret); "" from a client that sends none. */
    var loginSecret = ""
    /** academy: the client's capabilities (Login.capabilities); "" from a client that sends none. */
    var capabilities = ""

    companion object {
        fun createDefault(): LoginInfo {
            return LoginInfo(false, 0, 0, 0, 0, 0, 0, 0, "", "", ISAACPair(ISAACCipher(intArrayOf()), ISAACCipher(intArrayOf())), 0, IntArray(Login.CACHE_INDEX_COUNT))
        }
    }

    override fun toString(): String {
        return "ads:$showAds,wm:$windowMode,sw:$screenWidth,sh:$screenHeight,dm:$displayMode,adid:$adAffiliateId,settings:$settingsHash,pkt:$currentPacketCount,un:$username,pw:$password"
    }
}
