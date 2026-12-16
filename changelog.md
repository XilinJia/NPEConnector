# 1.3.0

* implemented getChapters
* added accessibility in Episodes

# 1.2.0

* a full connector with NewPipe NewPipeExtractor
* when a media has too many audio streams, full sets are sent for the preferred locales, and only one stream for all other locales
* PodciniLib upped to 1.1.10
* Kotlin upped to 2.5.0

# 1.1.12

* enhanced getting episodes from playlist
    * allow episodes with no update date
    * return after a loop getting no new episodes, to work around infinite list

# 1.1.11

* NewPipeExtractor upped to 0.27.1
* cleared unnecessary dependencies

# 1.1.10

* PodciniLib upped to 1.1.8

# 1.1.9

* PodciniLib upped to 1.1.7
* some dependencies update

# 1.1.8

* PodciniLib upped to 1.1.6
* amended downloader
* kotlin upped to 2.4.21

# 1.1.7

* PodciniLib upped to 1.1.5
* kotlin upped to 2.4.20
* some dependencies update

# 1.1.6

* upped PodciniLib to 1.1.4

# 1.1.5

* upped PodciniLib to 1.1.3
* gradle upped to 9.7.1 
* upped some dependencies and removed some unused ones

# 1.1.4

* some dependencies update

# 1.1.3

* upped PodciniLib to 1.1.2

# 1.1.2

* upped PodciniLib to 1.1.1

# 1.1.1

* enabled hasVideo option in buildFeed
* enable isAudio option in buildEpisode
* contentFilter is a parameter rather than an open member in both FeedSearcher and MediaSearcher

# 1.1.0

* FeedSearcher includes both channels and playlists
* added MediaSearcher
* both searchers are open to extend
* in both searchers, contentFilter can be overridden

# 1.0.2

* channelInfo in FeedBuilder is made public

# 1.0.1

* made internal members in FeedBuilder public

# 1.0.0

* first release
