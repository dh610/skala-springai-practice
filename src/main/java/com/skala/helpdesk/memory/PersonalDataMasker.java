package com.skala.helpdesk.memory;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 대화 이력에 저장하기 전 형식이 고정된 개인정보를 가린다.
 *
 * <p>주민등록번호·카드번호는 SafetyAdvisor가 요청 단계에서 아예 막지만, 전화번호와 이메일은
 * 상담에 필요한 값이라 막을 수 없다("연락처를 010-...로 바꿔주세요"). 모델과 도구에는 원문이
 * 그대로 가고 DB에 남는 값만 가린다.
 *
 * <p>이름·주소는 고정 형식이 없어 정규식으로 구분할 수 없다. 여기서는 다루지 않는다.
 */
@Component
public class PersonalDataMasker {

    private static final Pattern PHONE =
            Pattern.compile("\\b(01[016-9])[-. ]?(\\d{3,4})[-. ]?(\\d{4})\\b");
    private static final Pattern EMAIL =
            Pattern.compile("\\b([\\w.%+-])[\\w.%+-]*@([\\w-]+\\.[\\w.-]+)\\b");

    public String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = PHONE.matcher(text).replaceAll(result ->
                result.group(1) + "-****-" + result.group(3));
        return EMAIL.matcher(masked).replaceAll(result ->
                Matcher.quoteReplacement(result.group(1) + "***@" + result.group(2)));
    }
}
