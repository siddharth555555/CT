package com.ct.user;

/** Why a login code is asked for, so the number can be checked before an SMS is spent. */
public enum CodePurpose {
    /** The number must have an account (joined, or invited by someone). */
    LOGIN,
    /** The number must not have joined yet; an invited number may sign up. */
    SIGNUP
}
