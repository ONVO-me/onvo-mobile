"""Shared configuration and EN/AR selector dictionaries for ONVO E2E tests."""
import os

ANDROID_DEBUG_APP = "me.onvo.onvo.kmp.dev"
ANDROID_ACTIVITY = "me.onvo.composeApp.MainActivity"
IOS_BUNDLE_ID = "me.onvo.ONVO"

# Match labels from apps/ios/Sources/Resources/Localization/{en,ar}.json and KMP aliases.
LABELS = {
    "en": {
        "auth_markers": (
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
        "demo_entry": (
            "try demo",
            "demo",
            "continue as guest",
            "browse as guest",
            "guest",
            "explore without",
            "skip",
        ),
        "tab_timeline": ("timeline", "home", "onvo home"),
        "tab_discover": ("discover", "search", "explore"),
        "tab_inbox": ("inbox", "messages"),
        "tab_notifications": ("notifications", "alerts"),
        "tab_profile": ("profile", "account", "me"),
        "settings": ("settings", "menu", "more"),
        "appearance": (
            "appearance & language",
            "appearance",
            "theme and language",
            "theme",
            "language",
        ),
        "arabic": ("العربية", "arabic"),
        "english": ("english",),
        "done": ("done", "تم", "close", "إغلاق"),
        "back": ("back", "close", "navigate up"),
        "sign_in_submit": ("sign in", "log in", "continue"),
        "identifier_field": ("username", "email", "username, email, or phone"),
        "password_field": ("password",),
    },
    "ar": {
        "auth_markers": (
            "onvo",
            "تسجيل الدخول",
            "إنشاء حساب",
            "مرحبًا",
            "اسم المستخدم",
            "البريد الإلكتروني",
        ),
        "tab_timeline": ("الموجز", "التايم لاين", "الرئيسية"),
        "tab_discover": ("بحث", "اكتشف", "استكشاف"),
        "tab_inbox": ("الوارد", "الرسائل"),
        "tab_notifications": ("الإشعارات",),
        "tab_profile": ("الملف الشخصي", "الحساب"),
        "settings": ("الإعدادات", "القائمة", "المزيد"),
        "appearance": ("المظهر واللغة", "السمة واللغة", "السمة", "اللغة"),
        "arabic": ("العربية",),
        "english": ("english",),
        "done": ("تم", "done", "إغلاق", "close"),
        "back": ("رجوع", "إغلاق", "عودة"),
    },
}


def row() -> str:
    return os.environ["ONVO_ROW"].strip().lower()


def app_id() -> str:
    return os.environ.get("ONVO_APP") or (
        IOS_BUNDLE_ID if row() == "ios" else ANDROID_DEBUG_APP
    )


def device_id() -> str:
    return os.environ.get("ONVO_DEVICE") or (
        "onvo-sim" if row() == "ios" else "emulator-5554"
    )
