/**
 * SmartBuy AI - Chatbot Input Validation & Security Module
 * Handles HTML sanitization, sensitive data detection, file attachment validation, and rate limiting.
 */

const ChatbotValidation = (function () {
  'use strict';

  // Rolling message timestamps for rate limiting
  let messageTimestamps = [];

  /**
   * Escape HTML entities to prevent XSS in customer inputs & AI output
   * @param {string} str
   * @returns {string}
   */
  function sanitizeHtml(str) {
    if (typeof str !== 'string') return '';
    return str
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  /**
   * Detect sensitive information that customers must NEVER send into chat
   * (Credit card numbers, CVVs, passwords, OTPs)
   * @param {string} text
   * @returns {{ containsSensitive: boolean, warning: string|null }}
   */
  function checkSensitiveContent(text) {
    if (!text || typeof text !== 'string') {
      return { containsSensitive: false, warning: null };
    }

    // Credit card / debit card numbers (13 to 19 digits, with or without spaces/dashes)
    const cardRegex = /\b(?:\d[ -]*?){13,19}\b/;
    if (cardRegex.test(text.replace(/[\s-]/g, '')) && /\b(?:\d{4}[ -]?){3,4}\b/.test(text)) {
      return {
        containsSensitive: true,
        warning: 'For your security, never share credit or debit card numbers in chat. SmartBuy AI will never ask for full card details here.'
      };
    }

    // CVV / CVC patterns (cvv: 123, cvc 1234)
    const cvvRegex = /\b(?:cvv|cvc|security\s*code)[\s:=]*\d{3,4}\b/i;
    if (cvvRegex.test(text)) {
      return {
        containsSensitive: true,
        warning: 'Never share your CVV or card security code. Our support team will never ask for this information.'
      };
    }

    // OTP patterns (otp: 123456, one time password)
    const otpRegex = /\b(?:otp|one\s*time\s*password|verification\s*code)[\s:=]*\d{4,8}\b/i;
    if (otpRegex.test(text)) {
      return {
        containsSensitive: true,
        warning: 'Do not share One-Time Passwords (OTPs) with anyone, including automated assistants or support agents.'
      };
    }

    // Password sharing patterns
    const pwdRegex = /\b(?:my\s*password\s*(?:is|=|:)|passphrase[\s:=]+)\S+/i;
    if (pwdRegex.test(text)) {
      return {
        containsSensitive: true,
        warning: 'Never reveal your account password in the chat window.'
      };
    }

    return { containsSensitive: false, warning: null };
  }

  /**
   * Rate limiter: max allowed messages per minute window
   * @returns {{ allowed: boolean, waitSeconds?: number }}
   */
  function checkRateLimit() {
    const now = Date.now();
    const config = window.CHATBOT_CONFIG || {};
    const maxPerMin = config.MAX_MESSAGES_PER_MINUTE || 20;

    // Filter out messages older than 60 seconds
    messageTimestamps = messageTimestamps.filter(t => now - t < 60000);

    if (messageTimestamps.length >= maxPerMin) {
      const oldest = messageTimestamps[0];
      const waitSeconds = Math.ceil((60000 - (now - oldest)) / 1000);
      return {
        allowed: false,
        waitSeconds: waitSeconds > 0 ? waitSeconds : 1
      };
    }

    messageTimestamps.push(now);
    return { allowed: true };
  }

  /**
   * Validate a single file attachment
   * @param {File} file
   * @param {number} currentCount
   * @returns {{ valid: boolean, error: string|null }}
   */
  function validateFile(file, currentCount) {
    const config = window.CHATBOT_CONFIG || {};
    const maxSize = config.MAX_FILE_SIZE_BYTES || 5 * 1024 * 1024; // 5MB
    const maxFiles = config.MAX_ATTACHMENTS_PER_MSG || 3;
    const allowedTypes = config.ALLOWED_FILE_TYPES || ['image/jpeg', 'image/png', 'image/webp', 'application/pdf', 'text/plain'];

    if (!file) {
      return { valid: false, error: 'No file selected.' };
    }

    if (currentCount >= maxFiles) {
      return { valid: false, error: `You can attach at most ${maxFiles} files per message.` };
    }

    if (file.size > maxSize) {
      const maxMb = Math.round(maxSize / (1024 * 1024));
      return { valid: false, error: `"${file.name}" exceeds the maximum allowed file size of ${maxMb}MB.` };
    }

    const fileType = file.type.toLowerCase();
    const isAllowed = allowedTypes.some(type => {
      if (type.endsWith('/*')) {
        return fileType.startsWith(type.replace('/*', ''));
      }
      return fileType === type;
    });

    if (!isAllowed) {
      return { valid: false, error: `"${file.name}" has an unsupported format. Allowed: Images (JPG, PNG, WEBP), PDF, TXT.` };
    }

    return { valid: true, error: null };
  }

  return {
    sanitizeHtml: sanitizeHtml,
    checkSensitiveContent: checkSensitiveContent,
    checkRateLimit: checkRateLimit,
    validateFile: validateFile
  };
})();

if (typeof module !== 'undefined' && module.exports) {
  module.exports = ChatbotValidation;
}
