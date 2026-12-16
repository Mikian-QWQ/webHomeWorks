package com.example.classmgmt.message.channel;

/**
 * 渠道调用结果。FAILED 表示明确未受理，可以重试；UNKNOWN 表示请求可能已经到达渠道，
 * 必须先核对回执，不能自动重发。
 */
public record SendResult(Outcome outcome, String receipt, String error) {
    public enum Outcome {
        ACCEPTED, FAILED, UNKNOWN
    }

    public static SendResult accepted(String receipt) {
        return new SendResult(Outcome.ACCEPTED, receipt, null);
    }

    public static SendResult failed(String error) {
        return new SendResult(Outcome.FAILED, null, error);
    }

    public static SendResult unknown(String error) {
        return new SendResult(Outcome.UNKNOWN, null, error);
    }
}
