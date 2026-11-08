package com.mathworksheet.common;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.springframework.http.HttpStatus;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 서버 PC 전용 기능(설계서 10장 "서버 PC 전용 기능"): localhost에서 온 요청만 받는다.
 * 폴더 경로 등록은 서버 디스크를 읽으므로 다른 PC에서는 막고 브라우저 업로드를 쓰게 한다.
 */
public final class LocalOnly {

    private LocalOnly() {
    }

    public static void require(HttpServletRequest request, String feature) {
        if (!isLocal(request.getRemoteAddr())) {
            throw new ApiException(HttpStatus.FORBIDDEN, feature + "은(는) 서버 PC에서만 할 수 있습니다.");
        }
    }

    public static boolean isLocal(String remoteAddr) {
        try {
            return remoteAddr != null && InetAddress.getByName(remoteAddr).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
