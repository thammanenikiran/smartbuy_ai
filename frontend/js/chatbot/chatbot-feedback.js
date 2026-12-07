/**
 * SmartBuy AI - Chatbot Feedback & Interaction Module
 * Handles message copy, retry, regenerate, helpful/not-helpful voting, and conversation rating.
 */

const ChatbotFeedback = (function () {
  'use strict';

  /**
   * Copy message text to system clipboard with visual toast/confirmation
   * @param {string} text
   * @param {HTMLElement} triggerBtn
   */
  async function copyMessageText(text, triggerBtn) {
    if (!text) return;

    try {
      if (navigator.clipboard && navigator.clipboard.writeText) {
        await navigator.clipboard.writeText(text);
      } else {
        // Fallback for older browsers
        const textarea = document.createElement('textarea');
        textarea.value = text;
        textarea.style.position = 'fixed';
        textarea.style.left = '-9999px';
        document.body.appendChild(textarea);
        textarea.select();
        document.execCommand('copy');
        document.body.removeChild(textarea);
      }

      // Visual feedback on button
      if (triggerBtn) {
        const originalIcon = triggerBtn.innerHTML;
        triggerBtn.innerHTML = '<i class="bi bi-check2 text-success"></i>';
        triggerBtn.setAttribute('title', 'Copied to clipboard');
        setTimeout(() => {
          triggerBtn.innerHTML = originalIcon;
          triggerBtn.setAttribute('title', 'Copy text');
        }, 2000);
      }
    } catch (err) {
      console.warn('ChatbotFeedback: Failed to copy text to clipboard', err);
    }
  }

  /**
   * Submit helpful / not helpful thumb rating for an assistant response
   * @param {string} convId
   * @param {string} msgId
   * @param {'helpful'|'unhelpful'} rating
   * @param {HTMLElement} btnElement
   */
  async function voteMessage(convId, msgId, rating, btnElement) {
    if (!msgId || !rating) return;

    // Toggle active state locally in session
    if (typeof ChatbotHistory !== 'undefined') {
      ChatbotHistory.updateMessage(msgId, { feedback: rating });
    }

    // Update UI buttons in the parent group
    if (btnElement) {
      const parentGroup = btnElement.closest('.sb-chatbot-msg-actions');
      if (parentGroup) {
        const allVotes = parentGroup.querySelectorAll('[data-feedback-vote]');
        allVotes.forEach(btn => btn.classList.remove('active'));
      }
      btnElement.classList.add('active');
    }

    // Post to backend if ChatbotApi is available
    if (typeof ChatbotApi !== 'undefined' && ChatbotApi.submitMessageFeedback) {
      try {
        await ChatbotApi.submitMessageFeedback(convId, msgId, rating);
      } catch (e) {
        // Silent catch: offline local session state is already saved
        console.warn('ChatbotFeedback: Backend feedback recording offline', e);
      }
    }
  }

  /**
   * Submit end-of-conversation 1-5 star rating & optional comment
   * @param {string} convId
   * @param {number} ratingStars 1-5
   * @param {string} comment
   * @returns {Promise<{success: boolean}>}
   */
  async function submitConversationRating(convId, ratingStars, comment = '') {
    if (!convId || ratingStars < 1 || ratingStars > 5) {
      return { success: false };
    }

    if (typeof ChatbotApi !== 'undefined' && ChatbotApi.rateConversation) {
      try {
        return await ChatbotApi.rateConversation(convId, ratingStars, comment);
      } catch (err) {
        console.warn('ChatbotFeedback: Rating submission offline', err);
      }
    }
    return { success: true };
  }

  return {
    copyMessageText: copyMessageText,
    voteMessage: voteMessage,
    submitConversationRating: submitConversationRating
  };
})();

if (typeof module !== 'undefined' && module.exports) {
  module.exports = ChatbotFeedback;
}
