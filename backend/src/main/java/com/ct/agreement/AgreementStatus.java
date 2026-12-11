package com.ct.agreement;

/**
 * PROPOSED (round n, by owner side or party) -> AGREED (other side accepts; locked), DECLINED or
 * WITHDRAWN. While PROPOSED the other side may send changes back: still PROPOSED, round n+1.
 */
public enum AgreementStatus {
    PROPOSED,
    AGREED,
    DECLINED,
    WITHDRAWN
}
