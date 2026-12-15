# 16.2 patch: the published APK is rebuilt from the fully patched source.
#
# Every push to main starts two workflows: android.yml (which builds and publishes) and the
# matching patch workflow. The 16.1 patch published at 20:35:05, then android.yml finished its
# own build of the pre-16.1 tree at 20:35:12 and overwrote the asset with it. This patch bumps
# the version and its workflow waits before publishing, so the asset that stays on the release
# is the build of the source that is actually on main.
import io
import sys

GRADLE = "app/build.gradle.kts"
RELEASE = "RELEASE-16.2.md"


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    return io.open(p, encoding="utf-8").read()


def write(p, t):
    io.open(p, "w", encoding="utf-8").write(t)


def rep(t, old, new, n=1):
    c = t.count(old)
    if c != n:
        die("expected %d match, found %d for: %s" % (n, c, old[:70]))
    return t.replace(old, new)


RELEASE_TEXT = """# Gold Intel 16.2 — نفس المصدر المنشور

النسخة 16.2 · versionCode جديد.

## اللي في النسخة دي

- مفيش تغيير في الشكل ولا في الأرقام: النسخة دي مبنية من نفس مصدر 16.0 و16.1 بالكامل
  (نظام التصميم · الشريط العلوي · شريط التنقل · الحركة · كروت صفحة التوصيات).
- السبب: كل دفع على main بيشغّل بناءين، وواحد منهم نشر نسخة قديمة بعد التانية. الووركفلو
  بقى يستنى قبل النشر عشان الملف اللي بيفضل على الريلز هو بناء المصدر اللي على main.

## اللي ما اتغيرش

كل الكروت والمؤشرات والاستراتيجيات والأرقام والحدود والأزرار، والتحديث كل 20 ثانية، والتيك
كل 3 ثواني، والإشعارات، والشارت، وحاسبة المخاطرة، والتصدير والفحص الذاتي.
"""


g = read(GRADLE)
g = rep(g, "versionCode = 46", "versionCode = 47")
g = rep(g, 'versionName = "16.1"', 'versionName = "16.2"')
write(GRADLE, g)
write(RELEASE, RELEASE_TEXT)

if "versionCode = 47" not in read(GRADLE) or 'versionName = "16.2"' not in read(GRADLE):
    die("Gradle version was not bumped")
print("verify: version bumped, release notes written")
print("done")
