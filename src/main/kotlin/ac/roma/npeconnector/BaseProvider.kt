package ac.roma.npeconnector

import ac.mdiq.podcini.shared.AudioSpec
import ac.mdiq.podcini.shared.CaptionSpec
import ac.mdiq.podcini.shared.ChapterIPC
import ac.mdiq.podcini.shared.EpisodeIPC
import ac.mdiq.podcini.shared.FeedIPC
import ac.mdiq.podcini.shared.MediaSpecs
import ac.mdiq.podcini.shared.USER_AGENT
import ac.mdiq.podcini.shared.prepareUrl
import ac.mdiq.podcini.sources.Provider
import ac.roma.npeconnector.FeedType.Companion.fromCode
import android.util.Log
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream
import java.net.URL
import kotlin.time.Duration.Companion.seconds

enum class FeedType(val code: Int) {
    YouTube(0),
    SoundCloud(1),
    PeerTube(3),
    Unknown(-1);
    companion object {
        fun fromCode(c: Int): FeedType {
            return FeedType.entries.firstOrNull { it.code == c } ?: Unknown
        }
    }
}

abstract class BaseProvider(val serviceId:Int): Provider.Stub() {
    val feedType: FeedType = fromCode(serviceId)

    protected val npService: StreamingService by lazy { NewPipe.getService(serviceId) }

    protected val CACHE: InfoCache = InfoCache.instance

    protected open val hasVideo: Boolean = true
    protected open val isAudio: Boolean = false

    protected fun userAgent(url: String): String {
        return when (feedType) {
            FeedType.YouTube -> {
                when {
                    YoutubeParsingHelper.isVisionOsStreamingUrl(url) -> YoutubeParsingHelper.getVisionOsUserAgent(null)
                    else -> USER_AGENT
                }
            }
            FeedType.SoundCloud -> ""
            FeedType.PeerTube -> USER_AGENT
            else -> USER_AGENT
        }
    }

    override fun canHandleUrl(url_: String): Int {
        return if (feedType == FeedType.YouTube) {
            val url = try { URL(url_) } catch (e: Exception) { return -1 }
            if (YoutubeParsingHelper.isYoutubeURL(url) || YoutubeParsingHelper.isYoutubeServiceURL(url)) 1 else -1
        } else -1
    }

    override fun buildEpisode(url: String): EpisodeIPC? {
        // TODO: get member only info: public org.schabi.newpipe.extractor.stream.StreamExtractor.Privacy getPrivacy() { /* compiled code */ }
        return getStreamInfo(url)?.toEpisodeIPC(isAudio = isAudio)
    }

    override fun getChapters(url: String): List<ChapterIPC> {
        val segments = getStreamInfo(url)?.streamSegments
//        segments?.forEach { Log.d(TAG, "${it.startTimeSeconds} ${it.channelName} ${it.title}") }
        return segments?.map { ChapterIPC(it.startTimeSeconds.seconds.inWholeMilliseconds, it.title, it.url, it.previewUrl) } ?: listOf()
    }

    override fun getEpisodeDescription(url: String): String? {
        return getStreamInfo(url)?.description?.content
    }

    override fun getCaptionSpecs(url: String): List<CaptionSpec> {
        return listOf()
    }

    protected open fun skipAudioStream(stream: AudioStream?): Boolean {
        return when(feedType) {
//            FeedType.PeerTube -> stream == null || stream.deliveryMethod == DeliveryMethod.TORRENT || (stream.deliveryMethod == DeliveryMethod.HLS && stream.format == MediaFormat.OPUS)
            else -> stream == null || stream.deliveryMethod == DeliveryMethod.TORRENT
        }
    }

    protected open fun filterVideoStream(stream: List<VideoStream>?): List<VideoStream>? {
        return when(feedType) {
            FeedType.PeerTube -> stream?.filter { it != null && it.deliveryMethod != DeliveryMethod.TORRENT && !it.content.contains("fragmented") }
            else -> stream
        }
    }

    override fun getMediaSpecs(url: String, preferredLocales: List<String>, force: Boolean): MediaSpecs {
        //        Log.d(TAG, "getMediaSpecs preferredLocales: ${preferredLocales.size}")
        val mediaSpecs = MediaSpecs()
        val streamInfo = getStreamInfo(url, force) ?: return mediaSpecs
        var aSpecs = listOf<AudioSpec>()
        val audioStreams = streamInfo.audioStreams
        if (audioStreams != null) {
            val size = audioStreams.size
            if (size > 100 && preferredLocales.isEmpty()) mediaSpecs.isComplate = false
            val collectedStreams = mutableSetOf<AudioSpec>()
            for (stream in audioStreams) {
                //                Log.d(TAG, "getMediaSpecs stream: ${stream.audioTrackId} ${stream.bitrate} ${stream.deliveryMethod} ${stream.format}")
                //                if (stream == null || stream.deliveryMethod == DeliveryMethod.TORRENT || (stream.deliveryMethod == DeliveryMethod.HLS && stream.format == MediaFormat.OPUS)) continue
                if (skipAudioStream(stream)) continue
                val locale = stream.audioLocale?.toLanguageTag()
                if (size > 100 && locale != null && collectedStreams.any { it.audioLocale == locale} && (preferredLocales.isEmpty() || preferredLocales.none { it.equals(locale, ignoreCase = true) })) continue
                collectedStreams.add(stream.toAudioSpec())
            }
            aSpecs = collectedStreams.toList().sortedWith(compareBy { it.bitrate })
        }
        val vSpecs = try { getSortedVStreams(listOf(), streamInfo.videoOnlyStreams, ascendingOrder = true, preferVideoOnlyStreams = true) } catch (e: Exception) { listOf() }
        val mSpecs = try { getSortedVStreams(filterVideoStream(streamInfo.videoStreams), listOf(), ascendingOrder = true, preferVideoOnlyStreams = false) } catch (e: Exception) { listOf() }
        mediaSpecs.audioSpecs = aSpecs
        mediaSpecs.videoSpecs = vSpecs
        mediaSpecs.muxedSpecs = mSpecs
        mediaSpecs.accessible = streamInfo.contentAvailability.toAccessibility()
        return mediaSpecs
    }

    protected fun getStreamInfo(url: String?, forceLoad: Boolean = false): StreamInfo? {
        if (url.isNullOrBlank()) return null
        //        Log.d(TAG, "getStreamInfo streamInfo==null: ${streamInfo == null}")
        val cacheType = InfoCache.Type.STREAM
        return if (forceLoad) {
            CACHE.removeInfo(serviceId, url, cacheType)
            try { StreamInfo.getInfo(npService, url).also { info -> CACHE.putInfo(serviceId, url, info, cacheType) } } catch (e: Exception) { null }
        } else {
            val cachedData = CACHE.getFromKey(serviceId, url, cacheType) as? StreamInfo
            cachedData ?: try { StreamInfo.getInfo(npService, url).also { info -> CACHE.putInfo(serviceId, url, info, cacheType) } } catch (e: Exception) { null }
        }
    }

    protected open fun isChannel(url: String): Boolean {
        try {
            val uURL =  Url(url)
            return uURL.encodedPath.startsWith("/channel") || uURL.encodedPath.startsWith("/@")
        } catch (e: Exception) {
            Log.e(TAG, "isChannel url is not valid $url")
            return false
        }
    }

    protected open fun isPlaylist(url: String): Boolean {
        try { return Url(url).encodedPath.startsWith("/playlist")
        } catch (e: Exception) {
            Log.e(TAG, "isPlaylist url is not valid $url")
            return false
        }
    }

    protected var fb: FeedBuilder? = null

    override fun buildFeed(url: String, index: Int): FeedIPC? {
        fb = FeedBuilder(feedType.name, url, npService)
        return runBlocking(Dispatchers.IO) {
            when {
                isChannel(url) -> {
                    fb?.channelInfo = ChannelInfo.getInfo(npService, url)
                    fb?.feedFromChannel(index, "", hasVideo = hasVideo)
                }
                isPlaylist(url) -> if (index == 0) fb?.feedFromPlaylist(hasVideo = hasVideo) else null
                else -> null
            }
        }
    }

    override fun getEpisodes(total: Int, since: Long): List<EpisodeIPC> {
        if (fb == null) return listOf()
        return runBlocking(Dispatchers.IO) {
            when {
                isChannel(fb!!.urlInit) -> fb!!.episodesFromChannel(total, since, isAudio = isAudio)
                isPlaylist(fb!!.urlInit) -> fb!!.episodesFromList(total, since, isAudio = isAudio)
                else -> listOf()
            }
        }
    }

    protected fun updateOtherTabs(url: String): FeedIPC? {
        if (feedType == FeedType.YouTube) {
            // channel tabs other than videos
            val uURL =  Url(url)
            val pathSegments = uURL.encodedPath.split("/")
            val channelUrl = "https://www.youtube.com/channel/${pathSegments[1]}"
            val channelInfo = ChannelInfo.getInfo(npService, channelUrl)
            fb = FeedBuilder(feedType.name, channelUrl, npService)
            fb?.channelInfo = channelInfo
            if (channelInfo?.tabs.isNullOrEmpty()) return null
            var index = -1
            var urlEnd = ""
            for (i in channelInfo.tabs.indices) {
                urlEnd = Url(channelInfo.tabs[i].url).encodedPath.split("/").last()
                val url_ = prepareUrl(channelInfo.tabs[i].url)
                if (url == url_) {
                    index = i
                    break
                }
            }
            if (index < 0) return null
            return runBlocking(Dispatchers.IO) {
                val feed_ = fb?.feedFromChannel(index, "")
                if (feed_ != null && urlEnd.isNotBlank()) feed_.title = "${feed_.title}: $urlEnd"
                feed_
            }
        } else return null
    }

    override fun feedToUpdate(url: String): FeedIPC? {
        var feed_: FeedIPC?
        when {
            isChannel(url) -> {
                fb = FeedBuilder(feedType.name, url, npService)
                fb?.channelInfo = ChannelInfo.getInfo(npService, url)
                //                Log.d(TAG, "feedToUpdate channelInfo: ${fb?.channelInfo} ${fb?.channelInfo?.tabs?.size}")
                runBlocking(Dispatchers.IO) { feed_ = fb?.feedFromChannel(0, "", hasVideo = hasVideo) }
            }
            isPlaylist(url) -> runBlocking(Dispatchers.IO) {
                fb = FeedBuilder(feedType.name, url, npService)
                feed_ = fb?.feedFromPlaylist(hasVideo = hasVideo)
            }
            else -> feed_ = updateOtherTabs(url)
        }
        feed_?.id = 0L
        return feed_
    }

    override fun feedsTitlesAtUrl(url_: String): List<String> {
        if (!isChannel(url_)) return listOf()
        val channelInfo = ChannelInfo.getInfo(npService, url_)
        val tabs = channelInfo.tabs
        val titles = mutableListOf<String>()
        for (i in tabs.indices) {
            val t = channelInfo.tabs[i]
            var url = t.url
            //            Log.d(TAG, "feedsTitlesAtUrl url: $url ${t.originalUrl} ${t.baseUrl}")
            if (!url.startsWith("http")) url = url_ + url
            try {
                val urlEnd = Url(url).encodedPath.split("/").last()
                //                if (urlEnd != "playlists" && urlEnd != "shorts") titles.add(urlEnd)
                titles.add(urlEnd)
            } catch (e: Exception) { Log.e(TAG, "feedsTitlesAtUrl tab url not valid: $url") }
        }
        return titles.toList()
    }

    companion object {
        private const val TAG = "BaseProvider"
    }
}
