package app.afterhours.data

/** Technical capability is independent from provider/recording authorization. */
enum class Permission { ALLOWED, RESTRICTED, UNKNOWN }
data class SourceCapability(val streaming:Boolean,val retainedCache:Permission,val permanentSave:Permission,val export:Permission,val note:String)
object SourcePolicy {
    fun capability(t:TrackEntity):SourceCapability = when(t.source) {
        "COMMONS"->if(DiscoveryRepository.allowedCommonsLicense(t.license,t.licenseUrl)) SourceCapability(true,Permission.ALLOWED,Permission.ALLOWED,Permission.ALLOWED,"Keep attribution and follow the recording license.") else SourceCapability(t.playable,Permission.UNKNOWN,Permission.UNKNOWN,Permission.UNKNOWN,"Recording license needs verification.")
        "YOUTUBE"->SourceCapability(true,Permission.RESTRICTED,Permission.RESTRICTED,Permission.RESTRICTED,"Unofficial source. Personal replay caching follows your app setting; YouTube's terms restrict retention outside authorized features. Permanent saving and export are disabled.")
        "AUDIUS"->SourceCapability(t.playable,Permission.UNKNOWN,Permission.UNKNOWN,Permission.UNKNOWN,"Public streaming, subject to creator conditions. Third-party retained caching hasn't been verified; saved audio is disabled.")
        "JAMENDO"->SourceCapability(t.playable,Permission.RESTRICTED,Permission.RESTRICTED,Permission.RESTRICTED,"API-wide offline restrictions apply. A track download flag doesn't override them.")
        "LOCAL","ORIGINAL"->SourceCapability(t.playable,Permission.ALLOWED,Permission.ALLOWED,Permission.ALLOWED,"Local audio. Preserve any applicable recording rights.")
        "PARTY"->SourceCapability(t.playable,Permission.RESTRICTED,Permission.RESTRICTED,Permission.RESTRICTED,"Temporary audio shared directly by a participant in this local room.")
        else->SourceCapability(false,Permission.UNKNOWN,Permission.UNKNOWN,Permission.UNKNOWN,"Metadata only; no audio.")
    }
    fun canCache(t:TrackEntity)=capability(t).retainedCache==Permission.ALLOWED && t.source=="COMMONS"
    /** Local behavior selected by the owner; it does not change provider permission status. */
    fun canWriteReplay(t:TrackEntity,personalYoutubeCache:Boolean)=canCache(t) || (personalYoutubeCache && t.source=="YOUTUBE" && t.playable)
    fun canReadReplay(t:TrackEntity?,asset:AudioAssetEntity):Boolean {
        if(t==null || t.id!=asset.trackId) return false
        return if(t.source=="YOUTUBE") asset.cachePermission==Permission.RESTRICTED.name
        else canCache(t) && asset.cachePermission==Permission.ALLOWED.name
    }
    fun canSave(t:TrackEntity)=capability(t).permanentSave==Permission.ALLOWED
}
