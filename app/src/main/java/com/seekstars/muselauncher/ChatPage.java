package com.seekstars.muselauncher;

final class ChatPage {
    static boolean hasSession(String cookies) {
        if (cookies != null) for (String raw : cookies.split(";")) {
            String cookie = raw.trim();
            if (cookie.startsWith("hatch_sess=")) {
                String value = cookie.substring("hatch_sess=".length()).trim();
                if (!value.isEmpty() && !"deleted".equalsIgnoreCase(value) && !"null".equals(value)) return true;
            }
        }
        return false;
    }

    static boolean loginPage(String url) {
        return url != null && url.matches("https://muse\\.ai/(?:auth/)?(?:login|sign-in|signin)(?:[/?#].*)?");
    }
}
