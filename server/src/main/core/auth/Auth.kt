package core.auth

import core.ServerConstants
import core.storage.AccountStorageProvider
import core.storage.InMemoryStorageProvider
import core.storage.SQLStorageProvider

object Auth {
    lateinit var authenticator: AuthProvider<*>
    lateinit var storageProvider: AccountStorageProvider

    fun configure() {
        storageProvider = if (ServerConstants.PERSIST_ACCOUNTS)
            SQLStorageProvider()
        else
            InMemoryStorageProvider()

        authenticator = if (ServerConstants.USE_AUTH)
            ProductionAuthenticator().also { it.configureFor(storageProvider) }
        else
            DevelopmentAuthenticator().also { it.configureFor(storageProvider) }
        // academy: "Remember me" tokens live beside the accounts, so a world without the database keeps none
        (storageProvider as? SQLStorageProvider)?.let { sql -> platform.accounts.LoginTokens.connect = sql::getConnection }
    }
}