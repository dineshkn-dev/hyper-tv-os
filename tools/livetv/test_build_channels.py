import contextlib
import io
import subprocess
import unittest
from unittest import mock

import build_channels as b


def channel(name, url, group="Tamil", logo=""):
    return {"name": name, "group": group, "logo": logo, "url": url, "headers": {}}


def select(text, hint="Tamil"):
    return b.select([("https://example.test/list.m3u", hint, list(b.parse(text)))])


class MergeTest(unittest.TestCase):
    def test_merges_same_name(self):
        out = b.merge([channel("Sun TV ", "http://a.test/1.m3u8"),
                       channel("sun tv (720p)", "http://b.test/2.m3u8", logo="l.png")])
        self.assertEqual(len(out), 1)
        self.assertEqual(out[0]["name"], "Sun TV")
        self.assertEqual(out[0]["logo"], "l.png")
        self.assertEqual([s["url"] for s in out[0]["sources"]],
                         ["http://a.test/1.m3u8", "http://b.test/2.m3u8"])

    def test_numbers_by_group_order_then_name(self):
        out = b.merge([channel("B", "u1", "Hindi Music"), channel("z", "u2"),
                       channel("A", "u3"), channel("K", "u4", "Kannada"),
                       channel("T", "u5", "Telugu")])
        self.assertEqual([(c["number"], c["name"]) for c in out],
                         [(1, "A"), (2, "z"), (3, "T"), (4, "K"), (5, "B")])


class FilterTest(unittest.TestCase):
    def test_hindi_keeps_only_music(self):
        chosen, _ = select('#EXTINF:-1 group-title="News",Aaj News\nhttp://a.test/n.m3u8\n'
                           '#EXTINF:-1 group-title="Music",Gaana\nhttp://a.test/m.m3u8\n', "Hindi")
        self.assertEqual([(c["name"], c["group"]) for c in chosen], [("Gaana", "Hindi Music")])

    def test_drops_token_and_drm(self):
        chosen, skipped = select(
            '#EXTINF:-1,Token\nhttp://a.test/x.m3u8?token=abc\n'
            '#EXTINF:-1,Login\nhttp://a.test/live/user/pass/12\n'
            '#EXTINF:-1,Dash\nhttp://a.test/x.mpd\n'
            '#EXTINF:-1,Drm after\n#KODIPROP:inputstream.adaptive.license_type=clearkey\nhttp://a.test/d.m3u8\n'
            '#KODIPROP:inputstream.adaptive.license_type=clearkey\n#EXTINF:-1,Drm before\nhttp://a.test/e.m3u8\n'
            '#EXTINF:-1,Sun TV\nhttp://a.test/paid.m3u8\n'
            '#EXTINF:-1,Free\nhttp://a.test/ok.m3u8\n')
        self.assertEqual([c["name"] for c in chosen], ["Free"])
        self.assertEqual(len(skipped), 6)


    def test_drops_portal_logins_and_signed_urls(self):
        chosen, skipped = select(
            '#EXTINF:-1,Portal\nhttp://a.test/live.ts?channelId=1&uid=2&deviceMac=00:1A:79:00:00:00\n'
            '#EXTINF:-1,Mac\nhttp://a.test/play?mac=00:1A:79:00:00:00\n'
            '#EXTINF:-1,Signed\nhttp://a.test/x.m3u8?hdnts=st=1~exp=2~hmac=ff\n')
        self.assertEqual(chosen, [])
        self.assertEqual(len(skipped), 3)

    def test_strips_repeated_option_prefix(self):
        items = list(b.parse('#EXTINF:-1,A\n#EXTVLCOPT:http-user-agent=#EXTVLCOPT:http-user-agent=X/1\n'
                             'http://a.test/a.m3u8\n'))
        self.assertEqual(items[0]["headers"], {"User-Agent": "X/1"})


    def test_blocklist_drops_sources_not_channels(self):
        bad = ["http://jalworld.test/a", "http://x.tataplay.test/a", "http://x.tatasky.test/a",
               "http://nw18live.cdn.jio.com/a", "https://raw.githubusercontent.com/amazeyourself/x/a.m3u8",
               "http://146.59.253.52:8080/a", "http://a.test/live.m3u8?psk=stream"]
        text = "".join(f"#EXTINF:-1,One\n{url}\n" for url in bad + ["http://good.test/a.m3u8"])
        chosen, skipped = select(text)
        self.assertEqual(len(skipped), len(bad))
        self.assertEqual(b.merge(chosen)[0]["sources"], [{"url": "http://good.test/a.m3u8", "headers": {}}])

    def test_allows_only_user_agent_and_referer(self):
        chosen, skipped = select(
            '#EXTINF:-1,Ok\n#EXTVLCOPT:http-user-agent=U\n#EXTVLCOPT:http-referrer=R\nhttp://a.test/1\n'
            '#EXTINF:-1,Cookie\n#EXTVLCOPT:http-cookie=c\nhttp://a.test/2\n'
            '#EXTINF:-1,Origin\n#EXTVLCOPT:http-origin=o\nhttp://a.test/3\n')
        self.assertEqual([(c["name"], c["headers"]) for c in chosen],
                         [("Ok", {"User-Agent": "U", "Referer": "R"})])
        self.assertEqual(len(skipped), 2)

    def test_drops_url_credentials(self):
        urls = ["http://u:p@a.test/x", "http://a.test/x?password=1", "http://a.test/x?auth=1",
                "http://a.test/x?wmsAuthSign=1", "http://a.test/x?md5=1", "http://a.test/x?expires=1"]
        chosen, skipped = select("".join(f"#EXTINF:-1,N\n{url}\n" for url in urls))
        self.assertEqual(chosen, [])
        self.assertEqual(len(skipped), len(urls))


class RepoTest(unittest.TestCase):
    def test_warns_when_listing_fails(self):
        failed = subprocess.CompletedProcess([], 1, stdout='{"message":"Not Found"}', stderr="HTTP 404")
        with mock.patch.object(b.subprocess, "run", return_value=failed), \
                contextlib.redirect_stderr(io.StringIO()) as err:
            self.assertEqual(b.repo_lists("a/b"), [])
        self.assertIn("a/b", err.getvalue())


class ReportTest(unittest.TestCase):
    def test_report_hides_credentials(self):
        _, skipped = select('#EXTINF:-1,Login\nhttp://a.test/live/bob/secret/12\n')
        dead = [channel("Gone", "http://u:pw@a.test/g.m3u8?key=abc")]
        text = b.report({}, skipped, dead)
        self.assertIn("Login", text)
        self.assertIn("http://a.test/g.m3u8", text)
        for secret in ("secret", "bob", "pw", "abc"):
            self.assertNotIn(secret, text)


if __name__ == "__main__":
    unittest.main()
