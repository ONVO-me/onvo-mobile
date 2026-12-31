"""Shared configuration and EN/AR selector dictionaries for ONVO 4.0 E2E tests."""
import os

ANDROID_DEBUG_APP = "me.onvo.onvo.kmp.dev"
ANDROID_ACTIVITY = "me.onvo.composeApp.MainActivity"
IOS_BUNDLE_ID = "me.onvo.ONVO"

# Match labels from ONVO 4.0 design/src/commonMain/composeResources/files/onvo/strings/
# plus v3.1.1 aliases for backward compatibility with harness unit tests.
LABELS = {
    "en": {
        "auth_markers": (
            "continue with username",
            "continue with email",
            "look around first",
            "onvo",
            "sign in",
            "log in",
            "continue with google",
            "continue with apple",
            "continue with x",
            "create account",
            "sign up",
            "welcome back",
            "username",
            "email",
        ),
        "email_entry": ("continue with username", "continue with email", "sign in with email", "email"),
        "step_continue": ("continue",),
        "demo_entry": (
            "look around first",
            "try demo",
            "demo",
            "continue as guest",
            "browse as guest",
            "guest",
            "explore without",
            "skip",
        ),
        # ONVO 4.0.1 5-tab bar: Home | Games | Inbox | Link | You
        "tab_timeline": ("home", "timeline", "onvo home"),
        "tab_games": ("games", "store"),
        "tab_build": ("create", "build", "studio"),
        "tab_link": ("link", "your link"),
        "tab_discover": ("discover", "games", "search", "explore"),
        "tab_inbox": ("inbox", "messages"),
        "tab_notifications": ("notifications", "alerts"),
        "tab_profile": ("you", "profile", "account", "me"),
        "settings": ("settings",),
        "profile_menu": ("settings", "more", "ellipsis", "menu", "options"),
        "dms": ("messages", "chats", "direct messages", "dm", "paperplane"),
        "premium": ("membership", "onvo plus", "plus", "premium"),
        "compose": ("compose", "new post", "share a post", "square.and.pencil"),
        "post_submit": ("post", "publish", "send"),
        "cancel": ("cancel", "إلغاء"),
        "appearance": (
            "appearance and language",
            "appearance & language",
            "theme and language",
            "appearance",
            "theme",
            "language",
            "slider.horizontal.3",
        ),
        "theme_light": ("light", "فاتح"),
        "theme_dark": ("dark", "داكن"),
        "language_row": ("language", "اللغة"),
        "arabic": ("العربية", "arabic"),
        "english": ("english",),
        "settings_crew": ("crew", "الفريق", "طاقم"),
        "studio_analytics": ("analytics", "الإحصاءات", "التحليلات"),
        "done": ("done", "تم", "close", "إغلاق"),
        "ok_alert": ("ok", "dismiss", "done", "حسناً", "موافق"),
        "back": (
            "back",
            "back to sign in",
            "close",
            "navigate up",
            "home",
            "timeline",
            "games",
            "build",
            "inbox",
            "notifications",
            "you",
            "profile",
        ),
        "sign_in_submit": ("sign in", "log in"),
        "forgot_password": ("forgot password?", "forgot password", "reset password"),
        "sign_up_switch": ("create an account", "sign up", "create account"),
        "sign_in_switch": ("sign in", "log in", "back to sign in"),
        "identifier_field": (
            "you@example.com or username",
            "username, email, or phone",
            "username or email",
            "username",
            "email",
        ),
        "password_field": ("your password", "password", "enter password"),
        "bookmarks": ("bookmarks", "bookmark", "saved posts"),
        "share": ("your onvo link", "my link", "share", "share post", "share profile"),
        "share_as_card": ("card", "share as card", "share as a card"),
        "share_as_link": ("link", "share as link"),
        "save_image": ("save image", "save", "photos"),
        "like": ("like",),
        "repost": ("repost",),
        "reply": ("reply",),
        "topic_tech": ("technology", "tech"),
        "search_field": ("search", "search onvo", "search games or creators", "search messages", "search people"),
        "games_store": ("store",),
        "games_rooms": ("rooms",),
        "games_library": ("library",),
        "inbox_all": ("all",),
        "inbox_chats": ("chats",),
        "inbox_anonymous": ("anonymous",),
        "inbox_groups": ("groups",),
        "inbox_requests": ("requests",),
        "seg_inbox": ("all", "inbox"),
        "seg_archive": ("archive",),
        "seg_sent": ("sent",),
        "dm_input": ("write a message…", "write a message", "message", "type a message"),
        "send_btn": ("send", "paperplane.fill", "arrow.up"),
        "notif_all": ("all",),
        "notif_replies": ("replies",),
        "notif_likes": ("likes",),
        "notif_follows": ("follows",),
        "edit_profile": ("edit profile", "edit"),
        "followers": ("followers",),
        "following": ("following",),
        "settings_account": ("sign-in and security", "account", "your account"),
        "settings_safety": ("privacy and safety", "safety", "safety & privacy", "privacy & safety"),
        "blocked_words": ("blocked words",),
        "sign_out": ("sign out", "log out"),
    },
    "ar": {
        "auth_markers": (
            "المتابعة باسم المستخدم",
            "متابعة باسم المستخدم",
            "المتابعة بالبريد الإلكتروني",
            "تصفّح أولًا",
            "onvo",
            "تسجيل الدخول",
            "إنشاء حساب",
            "مرحبًا",
            "اسم المستخدم",
            "البريد الإلكتروني",
        ),
        "email_entry": ("المتابعة باسم المستخدم", "متابعة باسم المستخدم", "المتابعة بالبريد الإلكتروني"),
        "step_continue": ("متابعة",),
        "tab_timeline": ("الرئيسية", "الموجز", "التايم لاين"),
        "tab_games": ("الألعاب", "المتجر"),
        "tab_build": ("اصنع", "ابنِ", "صانع الألعاب"),
        "tab_link": ("رابطي", "الرابط", "رابطك"),
        "tab_discover": ("الألعاب", "بحث", "اكتشف", "استكشاف"),
        "tab_inbox": ("الرسائل", "الوارد"),
        "tab_notifications": ("الإشعارات",),
        "tab_profile": ("أنت", "الملف الشخصي", "الحساب"),
        "settings": ("الإعدادات",),
        "profile_menu": ("الإعدادات", "المزيد", "القائمة", "ellipsis"),
        "dms": ("المحادثات", "الرسائل", "الرسائل المباشرة", "paperplane"),
        "premium": ("الاشتراكات", "بلس"),
        "compose": ("منشور جديد", "إنشاء", "كتابة", "compose", "square.and.pencil"),
        "appearance": ("المظهر واللغة", "السمة واللغة", "السمة", "اللغة", "المظهر", "slider.horizontal.3"),
        "theme_light": ("فاتح", "light"),
        "theme_dark": ("داكن", "dark"),
        "language_row": ("اللغة", "language"),
        "arabic": ("العربية",),
        "english": ("english",),
        "done": ("تم", "done", "إغلاق", "close"),
        "cancel": ("إلغاء", "cancel"),
        "back": ("رجوع", "إغلاق", "عودة", "الرئيسية", "الموجز", "الرسائل", "الوارد"),
        "games_store": ("المتجر",),
        "games_rooms": ("الغرف",),
        "games_library": ("المكتبة",),
        "inbox_all": ("الكل",),
        "inbox_chats": ("المحادثات",),
        "inbox_anonymous": ("المجهولة",),
        "sign_out": ("تسجيل الخروج",),
    },
}


def row() -> str:
    return os.environ["ONVO_ROW"].strip().lower()


def e2e_mode() -> str:
    explicit = os.environ.get("ONVO_E2E_MODE", "").strip().lower()
    if explicit:
        return explicit
    if os.environ.get("ONVO_E2E_DEMO", "").strip() == "0" and os.environ.get("ONVO_E2E_IDENTIFIER"):
        return "live"
    return "smoke"


def app_id() -> str:
    return os.environ.get("ONVO_APP") or (
        IOS_BUNDLE_ID if row() == "ios" else ANDROID_DEBUG_APP
    )


def device_id() -> str:
    return os.environ.get("ONVO_DEVICE") or (
        "onvo-sim" if row() == "ios" else "emulator-5554"
    )
