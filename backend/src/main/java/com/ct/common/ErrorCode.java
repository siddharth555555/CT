package com.ct.common;

import org.springframework.http.HttpStatus;

/**
 * Every error the API can return, in one place: a stable code for clients, its HTTP status and the
 * message shown to the user. Responses carry the code as {@code "code"}, so clients branch on the
 * code, never on message text.
 *
 * <p>To add an error, add a constant here and throw {@code new ApiException(ErrorCode.X)}.
 */
public enum ErrorCode {

    // 400 Bad Request
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Some fields are missing or invalid"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Request body is missing or is not valid JSON"),
    INVALID_PHONE(HttpStatus.BAD_REQUEST, "phone must be a valid 10-digit Indian mobile number"),
    INVALID_ROLE(HttpStatus.BAD_REQUEST, "SUPPLIER can't be a member; add them as a supplier instead"),
    INVALID_CREATOR_ROLE(HttpStatus.BAD_REQUEST, "A site is set up by its owner or its contractor"),
    INVALID_SUPPLY_ITEM(HttpStatus.BAD_REQUEST, "One or more items are not in the allowed supply list"),
    INVALID_PROJECT_ATTRIBUTE(HttpStatus.BAD_REQUEST, "One or more detail fields are not in the allowed list"),
    INVALID_DATE_RANGE(HttpStatus.BAD_REQUEST, "The end date can't be before the start date"),
    INVALID_UNIT(HttpStatus.BAD_REQUEST, "Unit is not in the allowed list"),
    INVALID_PAYMENT_MODE(HttpStatus.BAD_REQUEST, "Payment mode is not in the allowed list"),
    INVALID_PAYMENT_TARGET(HttpStatus.BAD_REQUEST, "Give exactly one of orderId or milestoneId"),
    FLOORS_REQUIRED(HttpStatus.BAD_REQUEST, "floors is required for a NEW_BUILD project"),
    INVALID_PAYEE(HttpStatus.BAD_REQUEST, "The other party must be an active member of the project other than an owner"),
    FILE_REQUIRED(HttpStatus.BAD_REQUEST, "Choose a file to attach"),
    INVALID_FILE_TYPE(HttpStatus.BAD_REQUEST, "Only photos (JPEG, PNG, WebP) and PDFs can be attached"),
    DUPLICATE_LOG_ITEM(HttpStatus.BAD_REQUEST, "Each item and unit can appear only once in a day's log"),
    DAILY_LOG_EMPTY(HttpStatus.BAD_REQUEST, "Add at least one item used or a note"),
    INVALID_DOCUMENT_CATEGORY(HttpStatus.BAD_REQUEST, "Category is not in the allowed list"),
    INVALID_LOCATION(HttpStatus.BAD_REQUEST, "Give both latitude and longitude, or neither"),
    PLAN_SOURCE_REQUIRED(HttpStatus.BAD_REQUEST, "Name the template (planTemplate) or the site to copy (planFromProjectId)"),
    INVALID_STAGE_ROLE(HttpStatus.BAD_REQUEST, "A stage's work and sign-off need a working role, not a viewer or supplier"),
    INVALID_PINCODE(HttpStatus.BAD_REQUEST, "A pincode is 6 digits"),
    INVALID_CATEGORY(HttpStatus.BAD_REQUEST, "A category needs a code (CAPITALS, digits or _) and a name without = or |"),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "The request could not be processed"),

    // 401 Unauthorized
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Login required"),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "Login token is invalid, expired or revoked; please log in again"),
    INVALID_OTP(HttpStatus.UNAUTHORIZED, "Invalid OTP"),
    OTP_EXPIRED(HttpStatus.UNAUTHORIZED, "No valid code for this number; send a new one"),
    USER_NOT_FOUND(HttpStatus.UNAUTHORIZED, "This account no longer exists"),
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "No account for this number; sign up instead"),

    // 403 Forbidden
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "You don't have permission to do this"),

    // 404 Not Found
    ENDPOINT_NOT_FOUND(HttpStatus.NOT_FOUND, "No such endpoint"),
    PROJECT_NOT_FOUND(HttpStatus.NOT_FOUND, "Project not found"),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "Member not found"),
    SUPPLIER_NOT_FOUND(HttpStatus.NOT_FOUND, "Supplier not found"),
    STAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "Stage not found"),
    MILESTONE_NOT_FOUND(HttpStatus.NOT_FOUND, "Milestone not found"),
    AGREEMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Agreement not found"),
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "Order not found"),
    ORDER_LINE_NOT_FOUND(HttpStatus.NOT_FOUND, "Order line not found"),
    DELIVERY_NOT_FOUND(HttpStatus.NOT_FOUND, "Delivery not found"),
    ATTACHMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Attachment not found"),
    DAILY_LOG_NOT_FOUND(HttpStatus.NOT_FOUND, "Nothing was logged for this day"),
    TEMPLATE_NOT_FOUND(HttpStatus.NOT_FOUND, "No stage template with this name"),
    CATALOG_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "Catalog item not found"),
    MARKET_NOT_AVAILABLE(HttpStatus.NOT_FOUND, "Finding suppliers is for owners and contractors"),
    PAYMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Payment not found"),
    RECEIPT_NOT_FOUND(HttpStatus.NOT_FOUND, "Payment received entry not found"),
    REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "Review not found"),
    STATEMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "This statement link has expired or doesn't exist"),
    NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Alert not found"),

    // 405 / 413 / 415
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This HTTP method is not supported here"),
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "This file is too large to attach"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content type not supported; send application/json"),

    // 409 Conflict
    ACCOUNT_EXISTS(HttpStatus.CONFLICT, "This number already has an account; log in instead"),
    ALREADY_MEMBER(HttpStatus.CONFLICT, "This person is already a member of the project"),
    LAST_OWNER(HttpStatus.CONFLICT, "A project must keep at least one owner"),
    PROJECT_ALREADY_STARTED(HttpStatus.CONFLICT, "This project has already started"),
    PROJECT_NOT_ACTIVE(HttpStatus.CONFLICT, "The project must be started (ACTIVE) for this"),
    PROJECT_COMPLETED(HttpStatus.CONFLICT, "This site is completed (handed over); no new orders or trucks"),
    INVALID_STATUS_CHANGE(HttpStatus.CONFLICT,
            "Use Start to begin a project; a started project can't go back to PLANNING"),
    INVALID_MILESTONE_STATE(HttpStatus.CONFLICT, "This milestone can't do that in its current state"),
    INVALID_AGREEMENT_STATE(HttpStatus.CONFLICT, "This agreement can't do that in its current state"),
    INVALID_STAGE_STATE(HttpStatus.CONFLICT, "This stage can't do that in its current state"),
    STAGE_SIGNOFF_REQUIRED(HttpStatus.CONFLICT, "This stage needs a sign-off before it can be marked done"),
    STAGE_WAIT_PENDING(HttpStatus.CONFLICT, "This stage's waiting time (e.g. curing) isn't over yet"),
    STAGE_NOT_DONE(HttpStatus.CONFLICT, "The linked stage must be done first"),
    PLAN_CHANGE_BLOCKED(HttpStatus.CONFLICT,
            "This change would remove stages that have started or have milestones"),
    STAGE_HAS_PROGRESS(HttpStatus.CONFLICT, "This stage has started; set it back to not started before removing it"),
    STAGE_HAS_PAYMENT(HttpStatus.CONFLICT, "A payment term is tied to this stage; change or close it first"),
    STAGE_AFTER_HANDOVER(HttpStatus.CONFLICT, "Handover must stay the last stage"),
    TEMPLATE_EXISTS(HttpStatus.CONFLICT, "You already have a stage template with this name"),
    INVALID_ORDER_STATE(HttpStatus.CONFLICT, "This order can't do that in its current state"),
    INVALID_DELIVERY_STATE(HttpStatus.CONFLICT, "This delivery can't do that in its current state"),
    TRUCK_PHOTO_REQUIRED(HttpStatus.CONFLICT, "Add a photo of the truck before confirming it"),
    DELIVERY_EXCEEDS_ORDER(HttpStatus.CONFLICT, "Delivered quantity can't be more than ordered"),
    OVERPAYMENT(HttpStatus.CONFLICT, "Payment is more than the balance due"),
    PROFILE_INCOMPLETE(HttpStatus.CONFLICT,
            "Add a business name, at least one catalog item and where you deliver before publishing"),
    INVALID_PAYMENT_STATE(HttpStatus.CONFLICT, "This payment was already answered"),
    INVALID_RECEIPT_STATE(HttpStatus.CONFLICT, "This entry was already answered"),
    REVIEW_NOT_ALLOWED(HttpStatus.CONFLICT,
            "Only the owner or contractor can rate a supplier, once something on the order was delivered"),
    REVIEW_ALREADY_REPLIED(HttpStatus.CONFLICT, "You already replied to this review"),
    SITE_PINCODE_REQUIRED(HttpStatus.CONFLICT, "Add the site's pincode in its details first"),
    ATTACHMENT_LOCKED(HttpStatus.CONFLICT,
            "Files can't be added or removed here any more (confirmed, done, approved or closed)"),
    DAILY_LOG_CLOSED(HttpStatus.CONFLICT, "This day's log can't be changed any more (or the day hasn't come yet)"),
    DOCUMENT_REPLACED(HttpStatus.CONFLICT, "A newer version of this document is already in the vault"),
    TOO_MANY_ATTACHMENTS(HttpStatus.CONFLICT, "This item already has the most files allowed"),
    DATA_CONFLICT(HttpStatus.CONFLICT, "This conflicts with existing data"),
    CONCURRENT_UPDATE(HttpStatus.CONFLICT, "This was changed by someone else; reload and try again"),

    // 429 Too Many Requests
    OTP_RESEND_TOO_SOON(HttpStatus.TOO_MANY_REQUESTS, "Please wait a minute before asking for another code"),
    OTP_LIMIT_REACHED(HttpStatus.TOO_MANY_REQUESTS, "Too many codes asked for; please try again later"),
    OTP_TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "Too many wrong codes; send a new one"),

    // 500 / 502
    OTP_SEND_FAILED(HttpStatus.BAD_GATEWAY, "Couldn't send or check the code right now; please try again"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong; please try again");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }
}
