package soko.ekibun.bangumi

import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import soko.ekibun.bangumi.api.bangumi.bean.TimeLine
import soko.ekibun.bangumi.api.bangumi.bean.TopicPost
import soko.ekibun.bangumi.api.bangumi.bean.UserInfo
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

        // Non-episode URLs must NOT be misclassified as single episodes
        assertEquals("https://bgm.tv/subject/266455/ep", WebActivity.getRakuen("https://bgm.tv/subject/266455/ep"))
        assertEquals("https://bgm.tv/ep/874068/edit", WebActivity.getRakuen("https://bgm.tv/ep/874068/edit"))
        assertEquals("https://bgm.tv/subject/266455", WebActivity.getRakuen("https://bgm.tv/subject/266455"))

        // Existing topic URLs still map properly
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
    fun testTimeLineParsingRatingsAndChineseNames() {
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
        assertEquals(7, items.size) // 1 header + 6 items
        assertTrue(items[0].isHeader)
        assertEquals("今天", items[0].header)

        // 101: unrated ep with subject card
        val t101 = items[1].t!!
        assertFalse(t101.isUserRating)
        assertEquals(7, t101.collectStar)
        assertEquals("7.00", String.format(Locale.US, "%.2f", t101.rateScore))
        assertEquals("水果篮子 第一季", t101.subjectNameCn)
        assertEquals("https://bgm.tv/subject/266455", t101.subjectUrl)

        // 102: user rated 8 + comment, card has 7.2 -> must use user's 8 and mark as user rating
        val t102 = items[2].t!!
        assertTrue(t102.isUserRating)
        assertEquals(8, t102.collectStar)
        assertEquals("8.00", String.format(Locale.US, "%.2f", t102.rateScore))
        assertEquals("愚者之夜", t102.subjectNameCn)
        assertEquals("很好看", t102.content)

        // 103: unrated subject with no distinct Chinese name -> no duplicate Chinese name
        val t103 = items[3].t!!
        assertFalse(t103.isUserRating)
        assertEquals(6, t103.collectStar)
        assertEquals("6.20", String.format(Locale.US, "%.2f", t103.rateScore))
        assertNull(t103.subjectNameCn)

        // 104: user rated 9 without comment and without card -> fallback to data-subject-name-cn
        val t104 = items[4].t!!
        assertTrue(t104.isUserRating)
        assertEquals(9, t104.collectStar)
        assertEquals("9.00", String.format(Locale.US, "%.2f", t104.rateScore))
        assertEquals("黄金神威", t104.subjectNameCn)
        assertEquals("", t104.content)

        // 105: say item -> no rating, no Chinese name, likes parsed despite data_like_reaction_motion_map
        val t105 = items[5].t!!
        assertFalse(t105.isUserRating)
        assertEquals(0, t105.collectStar)
        assertEquals(0f, t105.rateScore, 0.001f)
        assertNull(t105.subjectNameCn)
        assertEquals(1, t105.say?.likes?.size)
        assertEquals(1, t105.say?.likes?.first()?.total)

        // 106: commented WITHOUT rating -> not user rating, shows card score 8.10, no duplicate Chinese name
        val t106 = items[6].t!!
        assertFalse(t106.isUserRating)
        assertEquals(8, t106.collectStar)
        assertEquals("8.10", String.format(Locale.US, "%.2f", t106.rateScore))
        assertNull(t106.subjectNameCn)
        assertEquals("只评论不打分", t106.content)
    }

    @Test
    fun testUserSelfTimelineParsing() {
        val html = """
<div id="timeline">
  <h4 class="Header">昨天</h4>
  <ul>
    <li id="tml_201" class="clearit tml_item">
      <span class="info_full clearit">看过 <a href="https://bgm.tv/subject/593796" class="l">偽りのアリス</a>
        <div class="collectInfo"><div class="comment"><span class="starstop-s"><span class="starlight stars6"></span></span> 不错</div></div>
        <div class="card">
          <div class="container">
            <div class="inner">
              <p class="title"><a href="https://bgm.tv/subject/593796">虚妄爱丽丝 <small class="subtitle grey">偽りのアリス</small></a></p>
              <p class="rateInfo"><span class="starstop-one"><span class="starlight stars6"></span></span> <small class="fade">6.1</small></p>
            </div>
          </div>
        </div>
        <div class="post_actions date"><span class="titleTip">1天前</span> · mobile</div>
      </span>
    </li>
  </ul>
</div>
        """.trimIndent()

        val items = TimeLine.parseHtml(html, UserInfo(username = "self_user"))
        val t201 = items[1].t!!
        assertTrue(t201.isUserRating)
        assertEquals(6, t201.collectStar)
        assertEquals("6.00", String.format(Locale.US, "%.2f", t201.rateScore))
        assertEquals("虚妄爱丽丝", t201.subjectNameCn)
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
}
