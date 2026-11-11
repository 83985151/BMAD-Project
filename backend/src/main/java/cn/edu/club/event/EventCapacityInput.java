package cn.edu.club.event;

import com.fasterxml.jackson.databind.JsonNode;

public record EventCapacityInput(int capacity) {
    public static EventCapacityInput parse(JsonNode body) {
        if (body == null || !body.isObject()) throw new EventInputFailure("request", "请求须为容量对象");
        body.fieldNames().forEachRemaining(field -> {
            if (!"capacity".equals(field)) throw new EventInputFailure("request", "仅允许提交capacity，不允许修改核心字段、身份、归属或状态");
        });
        var value = body.get("capacity");
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() <= 0)
            throw new EventInputFailure("capacity", "容量须为正整数，最大2147483647");
        return new EventCapacityInput(value.intValue());
    }
}
