package core.auth

enum class AuthResponse {
    UnexpectedError,
    CouldNotAd,
    Success,
    InvalidCredentials,
    AccountDisabled,
    AlreadyOnline,
    Updated,
    FullWorld,
    LoginServerOffline,
    LoginLimitExceeded,
    BadSessionID,
    WeakPassword,
    MembersWorld,
    CouldNotLogin,
    Updating,
    TooManyIncorrectLogins,
    StandingInMembersArea,
    AccountLocked,
    ClosedBeta,
    InvalidLoginServer,
    MovingWorld,
    ErrorLoadingProfile,
    BannedUser,
    NotInWorld, // academy: 23, a watch of a character that is not in this world (platform.live.Watch; the client says so)
    CodeNeeded, // academy: 24, the password is right and the account has two-factor on: its code (platform.accounts.TwoFactor.game)
    CodeWrong // academy: 25, the code given with it is not
}
