package soko.ekibun.bangumi

import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import soko.ekibun.bangumi.api.bangumi.bean.*
import soko.ekibun.bangumi.ui.subject.SubjectSubActivity
import soko.ekibun.bangumi.ui.user.UserActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import java.util.Locale

class BangumiFixesTest {

    @Test
    fun testEpisodeUrlRoutingToRakuen() {
        val expected = "https://bgm.tv/rakuen/topic/ep/874068"
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/ep/874068"))
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/ep/874068#post_736845"))
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/ep/874068#comment_list"))
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/ep/874068/"))
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/ep/874068?from=timeline"))
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/subject/ep/874068"))
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/subject/ep/874068#post_736845"))
        assertEquals(expected, WebActivity.getRakuen("https://bangumi.tv/ep/874068"))
        assertEquals(expected, WebActivity.getRakuen("http://chii.in/subject/ep/874068"))
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/m/topic/ep/874068"))
        assertEquals(expected, WebActivity.getRakuen("https://bgm.tv/rakuen/topic/ep/874068"))

        assertEquals("https://bgm.tv/subject/266455/ep", WebActivity.getRakuen("https://bgm.tv/subject/266455/ep"))
        assertEquals("https://bgm.tv/ep/874068/edit", WebActivity.getRakuen("https://bgm.tv/ep/874068/edit"))
        assertEquals("https://bgm.tv/subject/266455", WebActivity.getRakuen("https://bgm.tv/subject/266455"))

        assertEquals(
            "https://bgm.tv/rakuen/topic/group/346386",
            WebActivity.getRakuen("https://bgm.tv/group/topic/346386")
        )
        assertEquals(
            "https://bgm.tv/rakuen/topic/subject/12345",
            WebActivity.getRakuen("https://bgm.tv/subject/topic/12345")
        )
    }

    @Test
    fun testTimeLineOnlyShowsActiveUserRatingAndChineseNames() {
        val html = """
<div id="timeline">
  <h4 class="Header">今天</h4>
  <ul>
    <li id="tml_101" class="clearit tml_item">
      <span class="avatar"><a href="https://bgm.tv/user/u1" class="avatar"><span class="avatarNeue" style="background-image:url('//lain.bgm.tv/pic/user/l/icon.jpg')"></span></a></span>
      <span class="info clearit"><a href="https://bgm.tv/user/u1" class="l">用户1</a> 看过 <a href="https://bgm.tv/subject/ep/874068" class="l">ep.12 楽しそうだね</a>
        <div class="card card_tiny">
          <div class="container">
            <div class="inner">
              <p class="title"><a href="https://bgm.tv/subject/266455">水果篮子 第一季 <small class="subtitle grey">フルーツバスケット 1st season</small></a></p>
              <p class="rateInfo"><span class="starstop-one"><span class="starlight stars7"></span></span> <small class="fade">7.0</small></p>
            </div>
          </div>
        </div>
        <div class="post_actions date"><span class="titleTip">10分钟前</span> · web</div>
      </span>
    </li>
    <li id="tml_102" class="clearit tml_item">
      <span class="info clearit"><a href="https://bgm.tv/user/u1" class="l">用户1</a> 看过 <a href="https://bgm.tv/subject/661692" data-subject-name-cn="愚者之夜" data-subject-name="フールナイト" class="l">フールナイト</a>
        <div class="collectInfo"><div class="comment"><span class="starstop-s"><span class="starlight stars8"></span></span> 很好看</div></div>
        <div class="card">
          <div class="container">
            <div class="inner">
              <p class="title"><a href="https://bgm.tv/subject/661692">愚者之夜 <small class="subtitle grey">フールナイト</small></a></p>
              <p class="rateInfo"><span class="starstop-one"><span class="starlight stars7"></span></span> <small class="fade">7.2</small></p>
            </div>
          </div>
        </div>
        <div class="post_actions date"><span class="titleTip">20分钟前</span> · mobile</div>
      </span>
    </li>
    <li id="tml_103" class="clearit tml_item">
      <span class="info clearit"><a href="https://bgm.tv/user/u1" class="l">用户1</a> 搁置了 <a href="https://bgm.tv/subject/8758" data-subject-name="ToHeart2" class="l">ToHeart2</a>
        <div class="card">
          <div class="container">
            <div class="inner">
              <p class="title"><a href="https://bgm.tv/subject/8758">ToHeart2 <small class="subtitle grey"></small></a></p>
              <p class="rateInfo"><span class="starstop-one"><span class="starlight stars6"></span></span> <small class="fade">6.2</small></p>
            </div>
          </div>
        </div>
        <div class="post_actions date"><span class="titleTip">30分钟前</span> · web</div>
      </span>
    </li>
    <li id="tml_104" class="clearit tml_item">
      <span class="info clearit"><a href="https://bgm.tv/user/u1" class="l">用户1</a> 看过 <a href="https://bgm.tv/subject/221127" data-subject-name-cn="黄金神威" data-subject-name="ゴールデンカムイ" class="l">ゴールデンカムイ</a>
        <div class="collectInfo"><span class="starstop-s"><span class="starlight stars9"></span></span> </div>
        <div class="post_actions date"><span class="titleTip">40分钟前</span> · web</div>
      </span>
    </li>
    <li id="tml_105" class="clearit tml_item">
      <span class="info clearit"><a href="https://bgm.tv/user/u1" class="l">用户1</a> <p class="status">今天天气真好</p>
        <div class="post_actions date"><a href="https://bgm.tv/user/u1/timeline/status/105" class="tml_comment l">回复</a> · <span class="titleTip">50分钟前</span> · mobile</div>
      </span>
    </li>
    <li id="tml_106" class="clearit tml_item">
      <span class="info clearit"><a href="https://bgm.tv/user/u1" class="l">用户1</a> 玩过 <a href="https://bgm.tv/subject/437526" class="l">影之刃零</a>
        <div class="collectInfo"><div class="comment">只评论不打分</div></div>
        <div class="card">
          <div class="container">
            <div class="inner">
              <p class="title"><a href="https://bgm.tv/subject/437526">影之刃零 <small class="subtitle grey">影之刃零</small></a></p>
              <p class="rateInfo"><span class="starstop-one"><span class="starlight stars8"></span></span> <small class="fade">8.1</small></p>
            </div>
          </div>
        </div>
        <div class="post_actions date"><span class="titleTip">1小时前</span> · web</div>
      </span>
    </li>
  </ul>
</div>
<script>
        var data_likes_list = {"105":{"0":{"type":50,"main_id":"1","value":"0","total":1,"emoji":"44","users":[{"username":"u2","nickname":"用户2"}]}}};
        var data_like_reaction_motion_map = {"141":"Question","62":"Squint"};
</script>
        """.trimIndent()

        val items = TimeLine.parseHtml(html)
        assertEquals(7, items.size)
        assertTrue(items[0].isHeader)

        // 101: unrated ep -> NO rating shown, Chinese title preserved
        val t101 = items[1].t!!
        assertFalse(t101.isUserRating)
        assertEquals(0, t101.collectStar)
        assertEquals(0f, t101.rateScore, 0.001f)
        assertEquals("水果篮子 第一季", t101.subjectNameCn)
        assertEquals("https://bgm.tv/subject/266455", t101.subjectUrl)

        // 102: user actively rated 8 -> shows real score 8
        val t102 = items[2].t!!
        assertTrue(t102.isUserRating)
        assertEquals(8, t102.collectStar)
        assertEquals("8", t102.collectStar.toString())
        assertEquals("愚者之夜", t102.subjectNameCn)
        assertEquals("很好看", t102.content)

        // 103: unrated subject -> NO rating shown, no duplicate Chinese name
        val t103 = items[3].t!!
        assertFalse(t103.isUserRating)
        assertEquals(0, t103.collectStar)
        assertNull(t103.subjectNameCn)

        // 104: user rated 9 without comment -> shows real score 9
        val t104 = items[4].t!!
        assertTrue(t104.isUserRating)
        assertEquals(9, t104.collectStar)
        assertEquals("黄金神威", t104.subjectNameCn)

        // 105: say item -> no rating, likes parsed
        val t105 = items[5].t!!
        assertFalse(t105.isUserRating)
        assertEquals(0, t105.collectStar)
        assertEquals(1, t105.say?.likes?.size)

        // 106: commented WITHOUT rating -> NO rating shown
        val t106 = items[6].t!!
        assertFalse(t106.isUserRating)
        assertEquals(0, t106.collectStar)
        assertEquals("只评论不打分", t106.content)
    }

    @Test
    fun testSubjectExactWeightedScoreFromHorizontalChart() {
        // Real distribution from subject 266455 (weighted sum = 11716, total = 1666 -> 7.0324...)
        val html = """
<div id="ChartWarpper">
  <div class="global_score">
    <span class="number">7.0</span>
    <small class="alarm">#2456</small>
  </div>
  <div><small><span property="v:votes">1666</span> votes</small></div>
  <ul class="horizontalChart">
    <li><span class="label">10</span><span class="count">(42)</span></li>
    <li><span class="label">9</span><span class="count">(101)</span></li>
    <li><span class="label">8</span><span class="count">(449)</span></li>
    <li><span class="label">7</span><span class="count">(593)</span></li>
    <li><span class="label">6</span><span class="count">(319)</span></li>
    <li><span class="label">5</span><span class="count">(105)</span></li>
    <li><span class="label">4</span><span class="count">(34)</span></li>
    <li><span class="label">3</span><span class="count">(14)</span></li>
    <li><span class="label">2</span><span class="count">(5)</span></li>
    <li><span class="label">1</span><span class="count">(4)</span></li>
  </ul>
  <div class="frdScore">好友评分 <span class="num">7.4</span> <a class="l">12 人评分</a></div>
</div>
        """.trimIndent()

        val rating = Subject.UserRating.parseRating(Jsoup.parse(html))
        assertEquals(2456, rating.rank)
        assertEquals(1666, rating.total)
        assertEquals(42, rating.count[9])
        assertEquals(4, rating.count[0])
        assertEquals("7.02", String.format(Locale.US, "%.2f", rating.exactScore))
        assertEquals("7.02", String.format(Locale.US, "%.2f", rating.score))
        assertEquals(7.4f, rating.friend_score, 0.001f)
        assertEquals(12, rating.friend_count)

        // Fallback when chart is empty
        val emptyRating = Subject.UserRating(score = 8.2f)
        assertEquals(8.2f, emptyRating.exactScore, 0.001f)
    }

    @Test
    fun testTopicPostSubReplySelectorPriority() {
        val html = """
<div id="post_12345" class="light_odd row row_reply clearit">
  <div class="post_actions re_info">
    <div class="action"><small><a href="#post_12345" class="floor-anchor">#1</a> - 2026-11-24 20:07</small></div>
    <div class="action"><a href="javascript:void(0);" class="icon" title="其他"></a></div>
    <div class="action"><a href="javascript:void(0);" onclick="subReply('ep', 874068, 12345, 0, 100, 200, 0)" class="icon" title="回复"></a></div>
    <div class="action"><a href="javascript:void(0);" class="like_dropdown" data-like-type="11"></a></div>
  </div>
  <div class="inner">
    <strong><a href="/user/alice" class="l">Alice</a></strong>
    <div class="reply_content"><div class="message clearit">hello ep</div></div>
  </div>
</div>
        """.trimIndent()

        val doc = Jsoup.parse(html)
        val post = TopicPost.parse(doc.selectFirst("#post_12345"))!!
        assertEquals("12345", post.pst_id)
        assertEquals("ep", post.model)
        assertEquals("12345", post.relate)
        assertEquals(11, post.likeType)
        assertEquals(1, post.floor)
        assertEquals("hello ep", post.pst_content.trim())
    }

    @Test
    fun testNotifyParser() {
        val html = """
<div id="columnInSubjectA">
  <a href="/erase/notify/all?gh=abcd1234" class="chiiBtn">全部标为已读</a>
  <div id="comment_list">
    <div id="item_9001" class="tml_item clearit">
      <span class="avatarNeue" style="background-image:url('//lain.bgm.tv/pic/user/l/000/12/34/123456.jpg')"></span>
      <div class="reply_content">
        <a href="/user/alice" class="l">Alice</a> 在你的章节讨论 <a href="/ep/874068#post_99" class="nt_link">ep.12</a> 中回复了你
      </div>
    </div>
  </div>
</div>
        """.trimIndent()

        val result = NotifyItem.parseHtml(html, markUnread = true)
        assertEquals("/erase/notify/all?gh=abcd1234", result.clearHref)
        assertEquals(1, result.items.size)
        val item = result.items[0]
        assertEquals("9001", item.id)
        assertEquals("alice", item.user.username)
        assertEquals("Alice", item.user.nickname)
        assertEquals("ep.12", item.title)
        assertEquals("https://bgm.tv/ep/874068#post_99", item.href)
        assertTrue(item.isUnread)
    }

    @Test
    fun testPmV2AndV1Parsers() {
        val v2ListHtml = """
<div class="pm-conversation-list">
  <a href="/pm/conversation/778899.chii" class="pm-conversation-item pm_new">
    <span class="avatarNeue" style="background-image:url('//lain.bgm.tv/pic/user/l/000/12/34/123456.jpg')"></span>
    <span class="pm-conversation-name">Bob</span>
    <span class="pm-conversation-date">2026-12-01</span>
    <span class="pm-conversation-desc">Re: 你好 / 明天见</span>
  </a>
</div>
        """.trimIndent()

        val list = PmItem.parseListHtml(v2ListHtml)
        assertEquals(1, list.size)
        assertEquals("778899", list[0].id)
        assertEquals("Bob", list[0].user.nickname)
        assertEquals("你好", list[0].title)
        assertEquals("Re: 明天见", list[0].content)
        assertTrue(list[0].isNew)
        assertEquals("https://bgm.tv/pm/conversation/778899.chii", list[0].url)

        val v2DetailHtml = """
<div class="pm-chat-panel">
  <div class="pm-chat-title"><strong><a href="/user/bob" class="l">Bob</a></strong></div>
  <div class="pm-message-list">
    <div class="pm-thread-label">关于番剧</div>
    <div class="pm-message">
      <a href="/user/bob" class="avatar"><span class="avatarNeue" style="background-image:url('//lain.bgm.tv/pic/user/l/icon.jpg')"></span></a>
      <div class="pm-message-body">你好呀</div>
      <div class="pm-message-info"><small>2026-12-01 10:00 / del</small></div>
    </div>
    <div class="pm-message pm-message-self">
      <a href="/user/me" class="avatar"><span class="avatarNeue" style="background-image:url('//lain.bgm.tv/pic/user/l/icon.jpg')"></span></a>
      <div class="pm-message-body">收到！</div>
      <div class="pm-message-info"><small>2026-12-01 10:05</small></div>
    </div>
  </div>
  <form>
    <input type="hidden" name="related" value="778899" />
    <input type="hidden" name="msg_receivers" value="123456" />
    <input type="hidden" name="formhash" value="hash999" />
    <input type="hidden" name="msg_title" value="Re: 关于番剧" />
  </form>
</div>
        """.trimIndent()

        val detail = PmItem.parseDetailHtml(v2DetailHtml)
        assertEquals("Bob", detail.title)
        assertEquals(3, detail.messages.size)
        assertTrue(detail.messages[0].isLabel)
        assertEquals("关于番剧", detail.messages[0].labelText)
        assertFalse(detail.messages[1].isSelf)
        assertEquals("你好呀", detail.messages[1].contentHtml)
        assertEquals("2026-12-01 10:00", detail.messages[1].time)
        assertTrue(detail.messages[2].isSelf)
        assertEquals("778899", detail.form.related)
        assertEquals("123456", detail.form.msgReceivers)
        assertEquals("hash999", detail.form.formhash)
    }

    @Test
    fun testUserProfileMonoGroupAndSubjectSubParsers() {
        val userHtml = """
<h1 class="nameSingle">
  <div class="headerAvatar"><a href="/user/wxs666ex" class="avatar"><span class="avatarNeue" style="background-image:url('//lain.bgm.tv/pic/user/c/000/94/32/943243_Y6p7c.jpg')"></span></a></div>
  <div class="inner"><div class="name"><a href="/user/wxs666ex">唯虚噬</a> <small class="grey">@wxs666ex</small></div></div>
</h1>
<div class="bio">每一天都是创世纪！</div>
        """.trimIndent()
        val profile = UserProfile.parseHtml(userHtml, "wxs666ex")
        assertEquals("wxs666ex", profile.user.username)
        assertEquals("唯虚噬", profile.user.nickname)
        assertEquals("943243", profile.pmUid)
        assertEquals("每一天都是创世纪！", profile.bio)

        val monoHtml = """
<h1 class="nameSingle"><a href="/character/276" title="本田透">本田透</a></h1>
<div class="infobox"><a href="//lain.bgm.tv/pic/crt/l/276.jpg" class="thickbox"><img src="//lain.bgm.tv/pic/crt/m/276.jpg" class="cover" /></a></div>
<ul id="infobox"><li><span class="tip">性别: </span>女</li></ul>
<div class="detail">温柔善良的女主角</div>
<ul class="browserList castTypeFilterList">
  <li class="item odd">
    <div class="innerLeftItem">
      <a href="/subject/266455" class="subjectCover"><img src="//lain.bgm.tv/pic/cover/m/266455.jpg" class="cover" /></a>
      <div class="inner">
        <h3><span class="ico_subject_type subject_type_2"></span><a class="l" href="/subject/266455">フルーツバスケット</a></h3>
        <span class="badge_job">主角</span>
        <small class="grey">水果篮子</small>
      </div>
    </div>
    <ul class="innerRightList">
      <li class="badge_actor"><a href="/person/27559" title="石見舞菜香" class="l">石見舞菜香</a></li>
    </ul>
  </li>
</ul>
        """.trimIndent()
        val mono = MonoDetail.parseHtml(monoHtml, MonoDetail.TYPE_CHARACTER, 276)
        assertEquals("本田透", mono.name)
        assertEquals("温柔善良的女主角", mono.summary)
        assertEquals(1, mono.infobox.size)
        assertEquals("性别" to "女", mono.infobox[0])
        assertEquals(1, mono.works.size)
        assertEquals(266455, mono.works[0].subject.id)
        assertEquals("主角", mono.works[0].role)
        assertEquals("石見舞菜香", mono.works[0].actors[0].name)

        val groupHtml = """
<h1 class="SecondaryNavTitle">靠谱人生茶话会</h1>
<div class="grp_box"><div class="line_detail">又名：CUP人生茶话会</div></div>
<table class="topic_list"><tbody>
  <tr class="topic even"><td class="subject"><a href="/group/topic/477204">Bangumi 用户抽卡</a></td><td class="author"><a href="/user/wataame">綿飴</a></td><td class="posts">116</td><td class="lastpost"><small>2026-12-1 20:21</small></td></tr>
</tbody></table>
        """.trimIndent()
        val group = GroupInfo.parseHtml(groupHtml, "boring")
        assertEquals("靠谱人生茶话会", group.title)
        assertEquals(1, group.topics.size)
        assertEquals(477204, group.topics[0].id)
        assertEquals(116, group.topics[0].replyCount)

        val boardHtml = """
<h1 class="nameSingle"><a href="/subject/266455">水果篮子</a></h1>
<table class="topic_list"><tbody>
  <tr class="odd"><td class="subject"><a href="/subject/topic/14978">排名讨论</a></td><td><a href="/user/u1">读者</a></td><td><small>5 replies</small></td><td>2026-11-01</td></tr>
</tbody></table>
        """.trimIndent()
        val board = SubjectSub.parseBoardHtml(boardHtml)
        assertEquals("水果篮子", board.title)
        assertEquals(1, board.items.size)
        assertEquals(14978, board.items[0].id)
        assertEquals(5, board.items[0].replyCount)

        val reviewsHtml = """
<div id="entry_list">
  <div class="item">
    <p class="cover"><img src="//lain.bgm.tv/pic/user/l/1.jpg" /></p>
    <div class="entry">
      <h2 class="title"><a href="/blog/295586">深度感想</a></h2>
      <div class="content"><a href="/blog/295586">正文摘要...</a></div>
      <div class="tools"><div class="time"><a href="/user/239537">Numpkim</a> · 2020-3-19 07:40 · <a href="/blog/295586">2 回复</a></div></div>
    </div>
  </div>
</div>
        """.trimIndent()
        val reviews = SubjectSub.parseReviewsHtml(reviewsHtml)
        assertEquals(1, reviews.items.size)
        assertEquals(295586, reviews.items[0].id)
        assertEquals(2, reviews.items[0].replyCount)

        val tagHtml = """
<ul id="browserItemList">
  <li id="item_10380" class="item"><img src="//lain.bgm.tv/pic/cover/l/10380.jpg" class="cover" /><h3><a href="/subject/10380">命运石之门</a> <small>STEINS;GATE</small></h3><p class="info">24话 / 2011年4月5日</p></li>
</ul>
        """.trimIndent()
        val tagRes = SubjectSub.parseTagHtml(tagHtml, Subject.TYPE_ANIME, "TV")
        assertEquals(1, tagRes.items.size)
        assertEquals(10380, tagRes.items[0].id)
        assertEquals("命运石之门", tagRes.items[0].name_cn)

        val crtListHtml = """
<div id="browserItemList">
  <div class="item light_odd">
    <a href="/character/276" class="avatar"><img src="//lain.bgm.tv/pic/crt/m/276.jpg" /></a>
    <h2 class="subtitle"><a href="/character/276" class="l">本田透</a> <span class="tip">本田透</span></h2>
    <div class="crt_info"><span class="badge_job">主角</span> 性别 女</div>
    <div class="actorBadge"><p><a href="/person/27559" class="l">石見舞菜香</a></p><p><span class="tip_j">CV</span></p></div>
  </div>
</div>
        """.trimIndent()
        val crtRes = SubjectSub.parseCharactersHtml(crtListHtml)
        assertEquals(1, crtRes.items.size)
        assertEquals("https://bgm.tv/character/276", crtRes.items[0].url)
        assertTrue(crtRes.items[0].summary!!.contains("石見舞菜香"))

        val prsnListHtml = """
<div id="columnInSubjectA">
  <div class="light_odd clearit">
    <a href="/person/142" class="avatar"><img src="//lain.bgm.tv/pic/crt/m/142.jpg" /></a>
    <h2 class="subtitle"><a href="/person/142">高屋奈月 <span class="tip">高屋奈月</span></a></h2>
    <div class="prsn_info"><span class="badge_job">原作</span><span class="badge_job">监修</span></div>
    <div class="prsn_info"><span class="tip">性别 女</span></div>
  </div>
</div>
        """.trimIndent()
        val prsnRes = SubjectSub.parsePersonsHtml(prsnListHtml)
        assertEquals(1, prsnRes.items.size)
        assertEquals("https://bgm.tv/person/142", prsnRes.items[0].url)
        assertTrue(prsnRes.items[0].summary!!.contains("原作 / 监修"))

        val colListHtml = """
<ul id="memberUserList">
  <li class="user">
    <a href="/user/1304350" class="avatar"><span class="avatarNeue" style="background-image:url('//lain.bgm.tv/pic/user/l/icon.jpg')"></span> Dolly</a>
    <span class="starlight stars8"></span>
    <p class="info">2026-11-28 19:33</p>
    <p class="comment">非常棒</p>
  </li>
</ul>
        """.trimIndent()
        val colRes = SubjectSub.parseCollectionsHtml(colListHtml)
        assertEquals(1, colRes.items.size)
        assertEquals("1304350", colRes.items[0].user?.username)
        assertEquals(8, colRes.items[0].rate)
        assertEquals("非常棒", colRes.items[0].comment)

        val indexHtml = """
<div id="header"><h1>精选目录</h1></div>
<div class="line_detail">经典动画推荐</div>
<ul id="browserItemList">
  <li id="item_12" class="item"><img src="//lain.bgm.tv/pic/cover/l/12.jpg" class="cover" /><h3><span class="ico_subject_type subject_type_2"></span><a href="/subject/12">ちょびっツ</a></h3><p class="info">2002年4月2日</p><div class="comment-box"><div class="text">神作</div></div></li>
</ul>
        """.trimIndent()
        val idxRes = SubjectSub.parseIndexHtml(indexHtml)
        assertEquals("精选目录", idxRes.title)
        assertEquals("经典动画推荐", idxRes.subtitle)
        assertEquals(1, idxRes.items.size)
        assertEquals(12, idxRes.items[0].id)
        assertTrue(idxRes.items[0].summary!!.contains("神作"))
    }

    @Test
    fun testResolveNativeRoutesComprehensive() {
        // Notify
        assertEquals(WebActivity.NativeRoute.NotifyRoute(true), WebActivity.resolveNativeRoute("https://bgm.tv/notify", ""))
        assertEquals(WebActivity.NativeRoute.NotifyRoute(false), WebActivity.resolveNativeRoute("https://bgm.tv/notify/all", ""))

        // PM
        assertEquals(WebActivity.NativeRoute.PmListRoute(PmItem.BOX_INBOX), WebActivity.resolveNativeRoute("https://bgm.tv/pm", ""))
        assertEquals(WebActivity.NativeRoute.PmListRoute(PmItem.BOX_INBOX), WebActivity.resolveNativeRoute("https://bgm.tv/pm/inbox.chii", ""))
        assertEquals(WebActivity.NativeRoute.PmListRoute(PmItem.BOX_OUTBOX), WebActivity.resolveNativeRoute("https://bgm.tv/pm/outbox.chii", ""))
        assertEquals(
            WebActivity.NativeRoute.PmDetailRoute("https://bgm.tv/pm/conversation/123.chii"),
            WebActivity.resolveNativeRoute("https://bgm.tv/pm/conversation/123.chii", "")
        )
        assertEquals(
            WebActivity.NativeRoute.PmDetailRoute("https://bgm.tv/pm/view/456.chii"),
            WebActivity.resolveNativeRoute("https://bgm.tv/pm/view/456.chii", "")
        )
        assertEquals(
            WebActivity.NativeRoute.PmComposeRoute("943243"),
            WebActivity.resolveNativeRoute("https://bgm.tv/pm/compose/943243.chii", "")
        )

        // Mono
        assertEquals(WebActivity.NativeRoute.MonoRoute("character", 276), WebActivity.resolveNativeRoute("https://bgm.tv/character/276", ""))
        assertEquals(WebActivity.NativeRoute.MonoRoute("person", 27559), WebActivity.resolveNativeRoute("https://bgm.tv/person/27559", ""))

        // Subject & Subpages
        assertEquals(WebActivity.NativeRoute.SubjectRoute(266455), WebActivity.resolveNativeRoute("https://bgm.tv/subject/266455", ""))
        assertEquals(WebActivity.NativeRoute.SubjectRoute(266455), WebActivity.resolveNativeRoute("https://bgm.tv/subject/266455/ep", ""))
        assertEquals(
            WebActivity.NativeRoute.SubjectSubRoute(SubjectSubActivity.MODE_BOARD, 266455),
            WebActivity.resolveNativeRoute("https://bgm.tv/subject/266455/board", "")
        )
        assertEquals(
            WebActivity.NativeRoute.SubjectSubRoute(SubjectSubActivity.MODE_REVIEWS, 266455),
            WebActivity.resolveNativeRoute("https://bgm.tv/subject/266455/reviews", "")
        )
        assertEquals(
            WebActivity.NativeRoute.SubjectSubRoute(SubjectSubActivity.MODE_CHARACTERS, 266455),
            WebActivity.resolveNativeRoute("https://bgm.tv/subject/266455/characters", "")
        )
        assertEquals(
            WebActivity.NativeRoute.SubjectSubRoute(SubjectSubActivity.MODE_PERSONS, 266455),
            WebActivity.resolveNativeRoute("https://bgm.tv/subject/266455/persons", "")
        )
        assertEquals(
            WebActivity.NativeRoute.SubjectSubRoute(SubjectSubActivity.MODE_COLLECTIONS, 266455, "collections", true),
            WebActivity.resolveNativeRoute("http://bgm.tv/subject/266455/collections?filter=friends", "")
        )

        // Tag & Index & Group
        assertEquals(
            WebActivity.NativeRoute.TagRoute("anime", "原创"),
            WebActivity.resolveNativeRoute("https://bgm.tv/anime/tag/%E5%8E%9F%E5%88%9B", "")
        )
        assertEquals(WebActivity.NativeRoute.IndexRoute(1024), WebActivity.resolveNativeRoute("https://bgm.tv/index/1024", ""))
        assertEquals(WebActivity.NativeRoute.GroupRoute("boring"), WebActivity.resolveNativeRoute("https://bgm.tv/group/boring", ""))
        assertEquals(WebActivity.NativeRoute.GroupRoute("boring"), WebActivity.resolveNativeRoute("https://bgm.tv/group/boring/forum", ""))

        // User vs Say
        assertTrue(WebActivity.resolveNativeRoute("https://bgm.tv/user/alice/timeline/status/999", "") is WebActivity.NativeRoute.SayRoute)
        assertEquals(
            WebActivity.NativeRoute.UserRoute("alice", UserActivity.TAB_TIMELINE),
            WebActivity.resolveNativeRoute("https://bgm.tv/user/alice", "")
        )
        assertEquals(
            WebActivity.NativeRoute.UserRoute("alice", UserActivity.TAB_COLLECTION, "anime", "collect"),
            WebActivity.resolveNativeRoute("https://bgm.tv/anime/list/alice/collect", "")
        )

        // Auth pages route natively; token/verify subpaths remain in WebView
        assertEquals(
            WebActivity.NativeRoute.LoginRoute(soko.ekibun.bangumi.ui.login.LoginActivity.MODE_LOGIN),
            WebActivity.resolveNativeRoute("https://bgm.tv/login", "")
        )
        assertEquals(
            WebActivity.NativeRoute.LoginRoute(soko.ekibun.bangumi.ui.login.LoginActivity.MODE_RESET_PASSWORD),
            WebActivity.resolveNativeRoute("https://bgm.tv/reset_password", "")
        )
        assertEquals(
            WebActivity.NativeRoute.LoginRoute(soko.ekibun.bangumi.ui.login.LoginActivity.MODE_SIGNUP),
            WebActivity.resolveNativeRoute("https://bgm.tv/signup", "")
        )
        assertNull(WebActivity.resolveNativeRoute("https://bgm.tv/reset_password?token=abc123", ""))
        assertNull(WebActivity.resolveNativeRoute("https://bgm.tv/signup/verify/123", ""))

        // New topic pages route natively
        assertEquals(
            WebActivity.NativeRoute.NewTopicRoute(soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_RAKUEN),
            WebActivity.resolveNativeRoute("https://bgm.tv/rakuen/new_topic", "")
        )
        assertEquals(
            WebActivity.NativeRoute.NewTopicRoute(soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_GROUP, "boring"),
            WebActivity.resolveNativeRoute("https://bgm.tv/group/boring/new_topic", "")
        )
        assertEquals(
            WebActivity.NativeRoute.NewTopicRoute(soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_SUBJECT, "266455"),
            WebActivity.resolveNativeRoute("https://bgm.tv/subject/266455/new_topic", "")
        )

        // Negative guards (MUST remain null -> handled by WebView)
        assertNull(WebActivity.resolveNativeRoute("https://bgm.tv/settings", ""))
        assertNull(WebActivity.resolveNativeRoute("https://bgm.tv/pm/create.chii", ""))
        assertNull(WebActivity.resolveNativeRoute("https://bgm.tv/blog/create", ""))
        assertNull(WebActivity.resolveNativeRoute("https://bgm.tv/group/my_topic", ""))
        assertNull(WebActivity.resolveNativeRoute("https://bgm.tv/ep/874068/edit", ""))
        assertNull(WebActivity.resolveNativeRoute("https://doujin.bgm.tv/subject/123", ""))
        assertNull(WebActivity.resolveNativeRoute("https://bgm.tv/user/alice", "https://bgm.tv/user/alice"))
    }

    @Test
    fun testInAppUpdateRepositoryAndVersionComparison() {
        assertEquals(
            "https://api.github.com/repos/dibin666/Bangumi/releases",
            soko.ekibun.bangumi.api.github.Github.RELEASES_API_URL
        )
        assertEquals(
            "https://github.com/dibin666/Bangumi",
            soko.ekibun.bangumi.api.github.Github.REPO_URL
        )

        // Same version -> no update prompt
        assertFalse(
            soko.ekibun.bangumi.util.AppUtil.isNewerRelease(
                tag = "alpha20261201-360",
                currentVersionName = "alpha20261201",
                currentVersionCode = 360
            )
        )
        // Older upstream or previous version -> no update prompt
        assertFalse(
            soko.ekibun.bangumi.util.AppUtil.isNewerRelease(
                tag = "alpha20250906-356",
                currentVersionName = "alpha20261201",
                currentVersionCode = 360
            )
        )
        // Legacy prerelease tag without numeric versionCode on same day -> no update prompt
        assertFalse(
            soko.ekibun.bangumi.util.AppUtil.isNewerRelease(
                tag = "alpha20261201-r3",
                currentVersionName = "alpha20261201",
                currentVersionCode = 360
            )
        )
        // Newer versionCode on same day -> update available
        assertTrue(
            soko.ekibun.bangumi.util.AppUtil.isNewerRelease(
                tag = "alpha20261201-361",
                currentVersionName = "alpha20261201",
                currentVersionCode = 360
            )
        )
        // Newer date and versionCode -> update available
        assertTrue(
            soko.ekibun.bangumi.util.AppUtil.isNewerRelease(
                tag = "alpha20261202-361",
                currentVersionName = "alpha20261201",
                currentVersionCode = 360
            )
        )

        // checkIgnore == true respects ignoredTag; checkIgnore == false (manual check) overrides it
        assertFalse(
            soko.ekibun.bangumi.util.AppUtil.shouldPromptUpdate(
                tag = "alpha20261202-361",
                checkIgnore = true,
                ignoredTag = "alpha20261202-361",
                currentVersionName = "alpha20261201",
                currentVersionCode = 360
            )
        )
        assertTrue(
            soko.ekibun.bangumi.util.AppUtil.shouldPromptUpdate(
                tag = "alpha20261202-361",
                checkIgnore = true,
                ignoredTag = "alpha20261201-360",
                currentVersionName = "alpha20261201",
                currentVersionCode = 360
            )
        )
        assertTrue(
            soko.ekibun.bangumi.util.AppUtil.shouldPromptUpdate(
                tag = "alpha20261202-361",
                checkIgnore = false,
                ignoredTag = "alpha20261202-361",
                currentVersionName = "alpha20261201",
                currentVersionCode = 360
            )
        )

        // Download URL prefers .apk asset and falls back to html_url
        val apkRelease = soko.ekibun.bangumi.api.github.bean.Release(
            tag_name = "alpha20261202-361",
            html_url = "https://github.com/dibin666/Bangumi/releases/tag/alpha20261202-361",
            assets = listOf(
                soko.ekibun.bangumi.api.github.bean.Release.Assets(
                    name = "SHA256SUMS.txt",
                    browser_download_url = "https://github.com/dibin666/Bangumi/releases/download/alpha20261202-361/SHA256SUMS.txt"
                ),
                soko.ekibun.bangumi.api.github.bean.Release.Assets(
                    name = "app-github-release.apk",
                    browser_download_url = "https://github.com/dibin666/Bangumi/releases/download/alpha20261202-361/app-github-release.apk"
                )
            )
        )
        assertEquals(
            "https://github.com/dibin666/Bangumi/releases/download/alpha20261202-361/app-github-release.apk",
            soko.ekibun.bangumi.util.AppUtil.resolveReleaseDownloadUrl(apkRelease)
        )

        val fallbackRelease = soko.ekibun.bangumi.api.github.bean.Release(
            tag_name = "alpha20261202-361",
            html_url = "https://github.com/dibin666/Bangumi/releases/tag/alpha20261202-361",
            assets = emptyList()
        )
        assertEquals(
            "https://github.com/dibin666/Bangumi/releases/tag/alpha20261202-361",
            soko.ekibun.bangumi.util.AppUtil.resolveReleaseDownloadUrl(fallbackRelease)
        )
    }

    @Test
    fun testNativeAuthHtmlParsing() {
        val loginHtml = """
            <form id="loginForm" method="post" name="login" action="/FollowTheRabbit">
              <input type="hidden" name="formhash" value="b97e1403">
              <input type="hidden" name="referer" value="/timeline">
              <input type="hidden" name="dreferer" value="/">
            </form>
        """.trimIndent()
        val state = soko.ekibun.bangumi.api.bangumi.BangumiAuthSession.parseFormState(loginHtml)
        assertEquals("b97e1403", state.formhash)
        assertEquals("/timeline", state.referer)
        assertFalse(state.isCloudflareChallenge)

        val errorHtml = """
            <div id="colunmNotice">
              <div class="message">
                <h2>呜咕，出错了</h2>
                <p class="text">验证码错误，请返回重试。</p>
                <p class="tip_j">/ <a href="/">返回首页</a></p>
              </div>
            </div>
        """.trimIndent()
        val errNotice = soko.ekibun.bangumi.api.bangumi.BangumiAuthSession.parseNotice(errorHtml)
        assertTrue(errNotice.isError)
        assertEquals("呜咕，出错了", errNotice.title)
        assertEquals("验证码错误，请返回重试。", errNotice.message)

        val okResetHtml = """
            <div id="colunmNotice">
              <div class="message">
                <h2>密码重置邮件已发送</h2>
                <p class="text">请前往注册邮箱查收重置链接。</p>
              </div>
            </div>
        """.trimIndent()
        val okNotice = soko.ekibun.bangumi.api.bangumi.BangumiAuthSession.parseNotice(okResetHtml)
        assertFalse(okNotice.isError)
        assertEquals("请前往注册邮箱查收重置链接。", okNotice.message)

        assertTrue(
            soko.ekibun.bangumi.api.bangumi.BangumiAuthSession.isCloudflareChallenge(
                "<div class=\"cf-turnstile\"></div>"
            )
        )
    }

    @Test
    fun testNewTopicApiParsingAndResponse() {
        val rakuenHtml = """
            <div id="topicTabMain">
              <a href="javascript:void(0)" onclick="PostTo('boring','靠谱人生茶话会','group')">靠谱人生茶话会</a>
              <a href="javascript:void(0)" onclick="PostTo('266455','%E6%B0%B4%E6%9E%9C%E7%AF%AE%E5%AD%90','subject')">水果篮子</a>
            </div>
            <div id="rakuen_new_topic">
              <form name="new_comment" method="post" action="/group/boring/topic/new">
                <input type="hidden" name="formhash" value="abc12345">
                <input type="submit" name="submit" value="加上去">
              </form>
            </div>
        """.trimIndent()
        val parsed = soko.ekibun.bangumi.api.bangumi.NewTopicApi.parseRakuenNewTopicHtml(rakuenHtml)
        assertFalse(parsed.needLogin)
        assertEquals("abc12345", parsed.formhash)
        assertEquals("加上去", parsed.submitValue)
        assertEquals(1, parsed.groups.size)
        assertEquals("boring", parsed.groups[0].id)
        assertEquals("靠谱人生茶话会", parsed.groups[0].name)
        assertEquals(1, parsed.subjects.size)
        assertEquals("266455", parsed.subjects[0].id)
        assertEquals("水果篮子", parsed.subjects[0].name)

        val okResp = soko.ekibun.bangumi.api.bangumi.NewTopicApi.parseCreateResponse(
            statusCode = 302,
            locationHeader = "/group/topic/477999",
            bodyHtml = "",
            defaultModel = "group"
        )
        assertTrue(okResp.success)
        assertEquals("group", okResp.topicModel)
        assertEquals(477999, okResp.topicId)

        val errResp = soko.ekibun.bangumi.api.bangumi.NewTopicApi.parseCreateResponse(
            statusCode = 200,
            locationHeader = "",
            bodyHtml = """<div id="colunmNotice"><div class="message"><h2>呜咕，出错了</h2><p class="text">标题不能为空</p></div></div>""",
            defaultModel = "group"
        )
        assertFalse(errResp.success)
        assertEquals("标题不能为空", errResp.message)
    }

    @Test
    fun testNewTopicRealHtmlDropdownAndAutocomplete() {
        val realHtml = """
            <div id="topicTabMain">
              <div id="topic_subject">
                <ul class="rakuen_subject_list">
                  <li><a href="#;" class="l" onclick="PostTo(207491,'%E3%82%A2%E3%82%A4%E3%82%AB%E3%83%84%E3%82%B9%E3%82%BF%E3%83%BC%E3%82%BA%21+2%E5%B9%B4%E7%9B%AE','subject')">アイカツスターズ! 2年目</a></li>
                  <li><a href="#;" class="l" onclick="PostTo(11577,'THE+IDOLM%40STER','subject')">THE IDOLM@STER</a></li>
                </ul>
              </div>
              <div id="topic_group">
                <ul class="rakuen_subject_list">
                  <li><a href="#;" class="l" onclick="PostTo(5823,'%E5%90%8C%E4%BA%BA%E9%9F%B3%E4%B9%90+%2F+Doujin+Music 小组','grp')">同人音乐 / Doujin Music</a></li>
                  <li><a href="#;" class="l" onclick="PostTo(4116,'%E7%94%A8%E6%88%B7%E8%84%9A%E6%9C%AC+%C2%B7+%E6%A0%B7%E5%BC%8F+%C2%B7+%E6%8F%92%E4%BB%B6 小组','grp')">用户脚本 · 样式 · 插件</a></li>
                </ul>
              </div>
            </div>
            <div id="rakuen_new_topic">
              <form name="new_comment" method="post" action="/subject//topic/new">
                <input type="hidden" name="formhash" value="ae1b2456">
                <input class="inputBtn" value="加上去" name="submit" type="submit" />
              </form>
            </div>
        """.trimIndent()
        val parsed = soko.ekibun.bangumi.api.bangumi.NewTopicApi.parseRakuenNewTopicHtml(realHtml)
        assertFalse(parsed.needLogin)
        assertEquals("ae1b2456", parsed.formhash)
        assertEquals(2, parsed.groups.size)
        assertEquals("5823", parsed.groups[0].id)
        assertEquals("同人音乐 / Doujin Music", parsed.groups[0].name)
        assertEquals(2, parsed.subjects.size)
        assertEquals("207491", parsed.subjects[0].id)
        assertEquals("アイカツスターズ! 2年目", parsed.subjects[0].name)

        // Subject JSON autocomplete parsing
        val json = """{"results":1,"list":[{"id":115001,"name":"エヴァ札","name_cn":"EVA花札"}]}"""
        val suggestions = soko.ekibun.bangumi.api.bangumi.NewTopicApi.parseSubjectSearchJson(json)
        assertEquals(1, suggestions.size)
        assertEquals("115001", suggestions[0].id)
        assertEquals("EVA花札", suggestions[0].name)
        assertEquals("エヴァ札", suggestions[0].subtitle)

        // Merge deduplication & target ID resolution
        val merged = soko.ekibun.bangumi.api.bangumi.NewTopicApi.mergeSuggestions(
            query = "同人",
            primary = parsed.groups,
            secondary = listOf(
                soko.ekibun.bangumi.api.bangumi.NewTopicApi.TargetOption("group", "doujinmusic", "同人音乐 / Doujin Music"),
                soko.ekibun.bangumi.api.bangumi.NewTopicApi.TargetOption("group", "boring", "靠谱人生茶话会")
            )
        )
        assertEquals(1, merged.size)
        assertEquals("5823", merged[0].id)

        assertEquals(
            "266455",
            soko.ekibun.bangumi.api.bangumi.NewTopicApi.resolveTargetId(
                rawInput = "https://bgm.tv/subject/266455",
                type = soko.ekibun.bangumi.api.bangumi.NewTopicApi.TYPE_SUBJECT,
                selected = null,
                candidates = parsed.subjects
            )
        )
        assertEquals(
            "5823",
            soko.ekibun.bangumi.api.bangumi.NewTopicApi.resolveTargetId(
                rawInput = "同人音乐 / Doujin Music",
                type = soko.ekibun.bangumi.api.bangumi.NewTopicApi.TYPE_GROUP,
                selected = null,
                candidates = parsed.groups
            )
        )
    }

    @Test
    fun testGadgetsParsingAndTinyGrailDetectionAndRoutes() {
        val html = """
            <div id="columnSearchB">
              <h2>我的组件</h2>
              <ul class="gadgetList list_my">
                <li class="clearit tml_item" id="item_4058">
                  <span class="avatar"><a href="/dev/app/4058"><img class="avatar" src="/img/no_icon_gadget.png"/></a></span>
                  <span class="info clearit">
                    <a class="btnToggleGadget btnRedSmall rr" href="/dev/app/4058/disable?gh=ae1b2456"><span>停用</span></a>
                    <h3><span class="badge_job">组件</span> <a class="title l" href="/dev/app/4058">Ti小圣杯组件增强版</a></h3>
                    <span class="tip_i">创建于 <span class="attr_timestamp">2025-6-13</span></span>
                    <span class="tip_i">更新 <span class="attr_lasttouch">2025-6-13</span></span>
                    <span class="tip_i"><span class="attr_collects">1</span> 人启用</span>
                    <p class="desc">增强版</p>
                  </span>
                </li>
              </ul>
              <h2>启用的组件</h2>
              <ul class="gadgetList list_collected">
                <li class="clearit tml_item" id="item_1143">
                  <span class="avatar"><a href="/dev/app/1143"><img class="avatar" src="/img/no_icon_gadget.png"/></a></span>
                  <span class="info clearit">
                    <a class="btnToggleGadget btnRedSmall rr" href="/dev/app/1143/disable?gh=ae1b2456"><span>停用</span></a>
                    <h3><span class="badge_job">组件</span> <a class="title l" href="/dev/app/1143">TinyGrail Exchange Plugin</a></h3>
                    <span class="tags">小圣杯 综合辅助 交易</span>
                    <span class="tip_i"><span class="attr_collects">10126</span> 人启用</span>
                    <p class="desc">“小圣杯”人物卡片交易系统</p>
                  </span>
                </li>
                <li class="clearit tml_item" id="item_5293">
                  <span class="info clearit">
                    <a class="btnToggleGadget btnGreenSmall rr" href="/dev/app/5293/enable?gh=ae1b2456"><span>启用</span></a>
                    <h3><span class="badge_job">组件</span> <a class="title l" href="/dev/app/5293">用户曾用名</a></h3>
                    <p class="desc">查看曾用名</p>
                    <p><span class="alarm">⚠️ 第三方 API 提示</span></p>
                  </span>
                </li>
              </ul>
            </div>
        """.trimIndent()

        val parsed = soko.ekibun.bangumi.api.bangumi.GadgetApi.parseSettingsGadgetsHtml(html)
        assertFalse(parsed.needLogin)
        assertEquals(1, parsed.myGadgets.size)
        assertEquals(2, parsed.collectedGadgets.size)
        assertEquals(2, parsed.enabledCount)
        assertTrue(parsed.hasTinyGrailEnabled)

        val tg = parsed.collectedGadgets[0]
        assertEquals(1143, tg.id)
        assertEquals("TinyGrail Exchange Plugin", tg.title)
        assertTrue(tg.enabled)
        assertTrue(tg.isTinyGrailPlugin)
        assertEquals(10126, tg.collectCount)
        assertEquals(listOf("小圣杯", "综合辅助", "交易"), tg.tags)

        val disabledItem = parsed.collectedGadgets[1]
        assertFalse(disabledItem.enabled)
        assertFalse(disabledItem.isTinyGrailPlugin)
        assertTrue(disabledItem.alarm.contains("第三方 API"))

        // Auto-detect vs manual override state transitions
        assertTrue(
            soko.ekibun.bangumi.model.TinyGrailManager.computeEnabledAfterGadgetSync(
                detectedInstalled = true,
                previousDetectedInstalled = null,
                autoDetect = true,
                currentEnabled = false,
                manualOverride = false
            )
        )
        assertFalse(
            soko.ekibun.bangumi.model.TinyGrailManager.computeEnabledAfterGadgetSync(
                detectedInstalled = true,
                previousDetectedInstalled = true,
                autoDetect = true,
                currentEnabled = false,
                manualOverride = true
            )
        )
        assertFalse(
            soko.ekibun.bangumi.model.TinyGrailManager.computeEnabledAfterGadgetSync(
                detectedInstalled = false,
                previousDetectedInstalled = true,
                autoDetect = true,
                currentEnabled = true,
                manualOverride = true
            )
        )
        assertTrue(
            soko.ekibun.bangumi.model.TinyGrailManager.computeEnabledAfterGadgetSync(
                detectedInstalled = false,
                previousDetectedInstalled = true,
                autoDetect = false,
                currentEnabled = true,
                manualOverride = true
            )
        )

        // Native route resolution for gadgets & tinygrail
        assertEquals(
            WebActivity.NativeRoute.GadgetsRoute,
            WebActivity.resolveNativeRoute("https://bgm.tv/settings/gadgets", "")
        )
        assertEquals(
            WebActivity.NativeRoute.TinyGrailRoute,
            WebActivity.resolveNativeRoute("https://bgm.tv/rakuen/home", "", tinyGrailEnabled = true)
        )
        assertNull(
            WebActivity.resolveNativeRoute("https://bgm.tv/rakuen/home", "", tinyGrailEnabled = false)
        )
        assertEquals(
            WebActivity.NativeRoute.TinyGrailRoute,
            WebActivity.resolveNativeRoute("https://tinygrail.com/", "", tinyGrailEnabled = true)
        )
        assertNull(
            WebActivity.resolveNativeRoute("https://tinygrail.com/api/account/callback?code=1", "", tinyGrailEnabled = true)
        )
    }

    @Test
    fun testTinyGrailIcoCalculationAndJsonParsers() {
        val pred = soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.calculateIco(3500000.0, 47)
        assertEquals(4, pred.level)
        assertEquals(32500, pred.amount)
        assertEquals(92.31, pred.price, 0.01)

        assertEquals(
            "https://lain.bgm.tv/pic/crt/g/1.jpg",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeImageUrl("//lain.bgm.tv/pic/crt/g/1.jpg")
        )
        assertEquals(
            "https://tinygrail.mange.cn/cover/abc.jpg!w150",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeImageUrl("cover/abc.jpg")
        )
        assertEquals(
            "https://tinygrail.mange.cn/cover/abc.jpg!w150",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeImageUrl("/cover/abc.jpg")
        )
        assertEquals(
            "https://tinygrail.mange.cn/cover/a0c3.jpg!w150",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeCoverUrl(
                "https://tinygrail.oss-cn-hangzhou.aliyuncs.com/cover/a0c3.jpg",
                large = false
            )
        )
        assertEquals(
            "https://tinygrail.mange.cn/cover/a0c3.jpg!w480",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeCoverUrl(
                "https://tinygrail.oss-cn-hangzhou.aliyuncs.com/cover/a0c3.jpg",
                large = true
            )
        )
        assertEquals(
            "https://tinygrail.mange.cn/cover/a0c3.jpg!w150",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeImageUrl(
                "https://tinygrail.mange.cn/cover/a0c3.jpg!w150"
            )
        )
        assertEquals(
            "https://tinygrail.mange.cn/cover/anim.gif",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeCoverUrl(
                "https://tinygrail.oss-cn-hangzhou.aliyuncs.com/cover/anim.gif!w150",
                large = true
            )
        )
        assertEquals(
            "https://tinygrail.mange.cn/avatar/u1.jpg!w120",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeImageUrl("/avatar/u1.jpg")
        )
        assertEquals(
            "https://lain.bgm.tv/pic/crt/l/1.jpg",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeCoverUrl("//lain.bgm.tv/pic/crt/m/1.jpg", large = true)
        )
        assertEquals(
            "https://lain.bgm.tv/pic/crt/m/1.jpg",
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.normalizeCoverUrl("//lain.bgm.tv/pic/crt/g/1.jpg", large = false)
        )
        assertEquals("+12.50%", soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.formatFluctuation(0.125))
        assertEquals("₵1.57亿", soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.formatCurrency(157313248.7, true))

        val charaJson = com.google.gson.JsonParser.parseString(
            """{"CharacterId":1,"Id":1,"Name":"鲁路修","Icon":"//lain.bgm.tv/pic/crt/g/1.jpg","Total":17000,"Current":99,"Fluctuation":0.05,"Level":2,"Stars":3}"""
        ).asJsonObject
        val chara = soko.ekibun.bangumi.api.tinygrail.TinyGrailApi.parseCharacter(charaJson)
        assertEquals(1, chara.realCharacterId)
        assertEquals("鲁路修", chara.name)
        assertFalse(chara.isIco)
        assertEquals(99.0, chara.current, 0.01)

        val icoJson = com.google.gson.JsonParser.parseString(
            """{"Id":33078,"CharacterId":221117,"Name":"贝修莉娜","Begin":"2026-12-01T22:28:25","End":"2026-12-08T22:28:25","Total":3500000,"Users":47}"""
        ).asJsonObject
        val ico = soko.ekibun.bangumi.api.tinygrail.TinyGrailApi.parseCharacter(icoJson)
        assertTrue(ico.isIco)
        assertEquals(221117, ico.realCharacterId)
        assertEquals(33078, ico.icoId)

        // BalanceLog character ID extraction must parse #id from Description, never RelatedId
        assertEquals(
            listOf(29621),
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.extractCharacterIds("买入 #29621 花咲蕾 1股")
        )
        assertEquals(
            listOf(29621, 29622),
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.extractCharacterIds("连接圣殿 #29621 与 #29622（#29621）")
        )
        assertEquals(
            emptyList<Int>(),
            soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat.extractCharacterIds("每周分红")
        )
        val logWithWrongRelatedId = soko.ekibun.bangumi.api.tinygrail.TinyGrailBalanceLog(
            id = 999,
            change = -80.0,
            balance = 1000.0,
            amount = 1,
            description = "买入 #29621 花咲蕾",
            relatedId = 16 // e.g. userId that happens to be another character id
        )
        val logRow = soko.ekibun.bangumi.ui.tinygrail.TinyGrailListAdapter.balanceLogToRow(logWithWrongRelatedId)
        assertEquals(listOf(29621), logRow.characterIds)
        assertTrue(logRow.extraText.contains("+1股"))

        val bonusLog = soko.ekibun.bangumi.api.tinygrail.TinyGrailBalanceLog(
            id = 1000,
            change = 1000.0,
            balance = 2000.0,
            description = "每日签到奖励",
            relatedId = 16
        )
        val bonusRow = soko.ekibun.bangumi.ui.tinygrail.TinyGrailListAdapter.balanceLogToRow(bonusLog)
        assertTrue(bonusRow.characterIds.isEmpty())
    }

    @Test
    fun testInAppUpdateInstallStrategyAndHelpers() {
        val mgr = soko.ekibun.bangumi.util.AppUpdateManager
        assertEquals(
            soko.ekibun.bangumi.util.AppUpdateManager.InstallStrategy.LEGACY_FILE_URI,
            mgr.selectInstallStrategy(22)
        )
        assertEquals(
            soko.ekibun.bangumi.util.AppUpdateManager.InstallStrategy.LEGACY_FILE_URI,
            mgr.selectInstallStrategy(23)
        )
        assertEquals(
            soko.ekibun.bangumi.util.AppUpdateManager.InstallStrategy.LEGACY_FILE_PROVIDER,
            mgr.selectInstallStrategy(24)
        )
        assertEquals(
            soko.ekibun.bangumi.util.AppUpdateManager.InstallStrategy.LEGACY_FILE_PROVIDER,
            mgr.selectInstallStrategy(28)
        )
        assertEquals(
            soko.ekibun.bangumi.util.AppUpdateManager.InstallStrategy.PACKAGE_INSTALLER_SESSION,
            mgr.selectInstallStrategy(29)
        )
        assertEquals(
            soko.ekibun.bangumi.util.AppUpdateManager.InstallStrategy.PACKAGE_INSTALLER_SESSION,
            mgr.selectInstallStrategy(30)
        )
        assertEquals(
            soko.ekibun.bangumi.util.AppUpdateManager.InstallStrategy.PACKAGE_INSTALLER_AUTO,
            mgr.selectInstallStrategy(31)
        )
        assertEquals(
            soko.ekibun.bangumi.util.AppUpdateManager.InstallStrategy.PACKAGE_INSTALLER_AUTO,
            mgr.selectInstallStrategy(34)
        )

        assertEquals("bangumi_alpha20261202-364.apk", mgr.buildSafeApkFileName("alpha20261202-364"))
        assertEquals("bangumi_v1.2_beta_1.apk", mgr.buildSafeApkFileName("v1.2/beta:1"))
        assertEquals("bangumi_latest.apk", mgr.buildSafeApkFileName("   "))

        assertEquals("512 B", mgr.formatFileSize(512L))
        assertEquals("1.5 KB", mgr.formatFileSize(1536L))
        assertEquals("4.50 MB", mgr.formatFileSize((4.5 * 1024 * 1024).toLong()))

        val apkRelease = soko.ekibun.bangumi.api.github.bean.Release(
            tag_name = "alpha20261202-364",
            html_url = "https://github.com/dibin666/Bangumi/releases/tag/alpha20261202-364",
            assets = listOf(
                soko.ekibun.bangumi.api.github.bean.Release.Assets(
                    name = "app-github-release.apk",
                    browser_download_url = "https://github.com/dibin666/Bangumi/releases/download/alpha20261202-364/app-github-release.apk"
                )
            )
        )
        assertEquals(
            "https://github.com/dibin666/Bangumi/releases/download/alpha20261202-364/app-github-release.apk",
            mgr.resolveApkAssetUrl(apkRelease)
        )

        val htmlOnlyRelease = soko.ekibun.bangumi.api.github.bean.Release(
            tag_name = "alpha20261202-364",
            html_url = "https://github.com/dibin666/Bangumi/releases/tag/alpha20261202-364",
            assets = emptyList()
        )
        assertNull(mgr.resolveApkAssetUrl(htmlOnlyRelease))

        val tmpZip = java.io.File.createTempFile("test_valid_apk", ".apk")
        val tmpBad = java.io.File.createTempFile("test_invalid_apk", ".apk")
        try {
            tmpZip.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
            tmpBad.writeText("<html>404</html>")
            assertTrue(mgr.isZipHeaderValid(tmpZip))
            assertFalse(mgr.isZipHeaderValid(tmpBad))
        } finally {
            tmpZip.delete()
            tmpBad.delete()
        }
    }
}
