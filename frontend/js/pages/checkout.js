/**
 * SMARTBUY AI - Checkout Page Controller
 * Integrates saved address selection/creation (/api/customers/me/addresses),
 * Cash on Delivery (COD) checkout (/api/orders/checkout), and COD payment initiation (/api/payments/initiate).
 * Online payments remain disabled until live gateway configuration is implemented.
 */

const CheckoutPage = {
  cartData: null,
  addresses: [],
  selectedAddressId: null,

  async init() {
    const main = document.querySelector("main .container");
    if (!window.AuthService || !AuthService.isAuthenticated()) {
      if (main) {
        UIState.renderUnauthorized(main, {
          title: "Sign In Required for Checkout",
          message: "Please sign in to select your delivery address and place a Cash on Delivery order.",
          loginUrl: "login.html?redirect=checkout.html"
        });
      }
      return;
    }

    await Promise.all([
      this.loadAddresses(),
      this.loadCheckoutSummary()
    ]);
    this.initPaymentSelection();
    this.initCheckoutForm();
  },

  async loadAddresses() {
    const listEl = document.getElementById("saved-addresses-list");
    if (!listEl) return;

    try {
      this.addresses = await CustomerService.getAddresses();
      if (this.addresses.length === 0) {
        listEl.innerHTML = `<div style="font-size:0.86rem; color:#64748B; margin-bottom:1rem;">No saved delivery addresses found. Fill out the form below to save your delivery address.</div>`;
        this.selectedAddressId = null;
        return;
      }

      const defaultAddr = this.addresses.find(a => a.isDefault) || this.addresses[0];
      this.selectedAddressId = defaultAddr.id;

      listEl.innerHTML = `
        <div style="margin-bottom: 1.25rem;">
          <label class="form-label" style="display:block; margin-bottom:0.5rem;">Select Saved Delivery Address</label>
          <div style="display:grid; gap:0.75rem;">
            ${this.addresses.map(a => `
              <label style="display:flex; gap:0.75rem; align-items:flex-start; padding:0.85rem; border:1px solid #CBD5E1; border-radius:8px; cursor:pointer; background:#F8FAFC;">
                <input type="radio" name="saved-address-id" value="${UIState.escapeHTML(a.id)}" ${Number(a.id) === Number(this.selectedAddressId) ? "checked" : ""}>
                <div style="font-size:0.88rem; color:#334155;">
                  <div style="font-weight:700; color:#0F172A;">
                    ${UIState.escapeHTML(a.recipientName)} (${UIState.escapeHTML(a.addressType || "HOME")})
                    ${a.isDefault ? '<span style="font-size:0.72rem; background:#DBEAFE; color:#1D4ED8; padding:0.1rem 0.45rem; border-radius:999px; margin-left:0.4rem;">Default</span>' : ""}
                  </div>
                  <div>${UIState.escapeHTML(a.addressLine1)}${a.addressLine2 ? `, ${UIState.escapeHTML(a.addressLine2)}` : ""}</div>
                  <div>${UIState.escapeHTML(a.city)}, ${UIState.escapeHTML(a.state)} - ${UIState.escapeHTML(a.postalCode)}</div>
                  <div style="color:#64748B;">Phone: ${UIState.escapeHTML(a.phoneNumber)}</div>
                </div>
              </label>
            `).join("")}
            <label style="display:flex; gap:0.65rem; align-items:center; padding:0.65rem 0.85rem; border:1px dashed #94A3B8; border-radius:8px; cursor:pointer;">
              <input type="radio" name="saved-address-id" value="NEW">
              <span style="font-size:0.88rem; font-weight:600; color:#2563EB;">+ Use a new delivery address</span>
            </label>
          </div>
        </div>
      `;

      const formFields = document.getElementById("new-address-fields");
      const syncFieldsVisibility = () => {
        if (!formFields) return;
        formFields.style.display = this.selectedAddressId === "NEW" || !this.selectedAddressId ? "block" : "none";
      };
      syncFieldsVisibility();

      listEl.querySelectorAll('input[name="saved-address-id"]').forEach(r => {
        r.addEventListener("change", () => {
          this.selectedAddressId = r.value === "NEW" ? "NEW" : Number(r.value);
          syncFieldsVisibility();
        });
      });
    } catch {
      listEl.innerHTML = `<div style="font-size:0.85rem; color:#EF4444; margin-bottom:1rem;">Could not load saved addresses. Enter a delivery address below.</div>`;
    }
  },

  async loadCheckoutSummary() {
    const summaryContainer = document.getElementById("checkout-summary-items");
    const subtotalEl = document.getElementById("checkout-subtotal");
    const discountRow = document.getElementById("checkout-discount-row");
    const discountEl = document.getElementById("checkout-discount");
    const deliveryEl = document.getElementById("checkout-delivery");
    const totalEl = document.getElementById("checkout-total");
    if (!summaryContainer) return;

    try {
      this.cartData = await CartService.fetchCart();

      if (!this.cartData || !this.cartData.items || this.cartData.items.length === 0) {
        summaryContainer.innerHTML = `
          <div style="padding: 1.5rem; text-align: center; color: #94A3B8;">
            <i class="bi bi-cart-x" style="font-size: 2rem; display: block; margin-bottom: 0.5rem;"></i>
            Your cart is empty. Please add products before checking out.
            <div style="margin-top: 1rem;">
              <a href="products.html" class="btn-primary" style="padding: 0.4rem 1rem; font-size: 0.85rem;">Browse Catalogue</a>
            </div>
          </div>
        `;
        const placeBtn = document.getElementById("btn-place-order");
        if (placeBtn) placeBtn.disabled = true;
        return;
      }

      const items = this.cartData.items;
      summaryContainer.innerHTML = items.map(item => {
        const safeName = UIState.escapeHTML(item.productName);
        const safeImg = UIState.safeUrl(item.primaryImageUrl || item.productImage);
        return `
          <div style="display: flex; align-items: center; justify-content: space-between; gap: 1rem; padding: 0.75rem 0; border-bottom: 1px dashed #E2E8F0;">
            <div style="display: flex; align-items: center; gap: 0.75rem;">
              ${safeImg
                ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" style="width: 44px; height: 44px; object-fit: contain; background: #F8FAFC; border-radius: 6px; padding: 2px;">`
                : `<div style="width:44px;height:44px;display:flex;align-items:center;justify-content:center;background:#F8FAFC;border-radius:6px;color:#94A3B8;"><i class="bi bi-box"></i></div>`}
              <div>
                <div style="font-size: 0.9rem; font-weight: 600; color: #101B36;">${safeName}</div>
                <div style="font-size: 0.75rem; color: #64748B;">Qty: ${Number(item.quantity)} × ${UIState.formatINR(item.effectivePrice ?? item.unitPrice)}</div>
              </div>
            </div>
            <div style="font-weight: 700; font-size: 0.95rem; color: #101B36;">
              ${UIState.formatINR(item.itemSubtotal || ((item.effectivePrice ?? item.unitPrice) * item.quantity))}
            </div>
          </div>
        `;
      }).join("");

      if (subtotalEl) subtotalEl.textContent = UIState.formatINR(this.cartData.subtotal);
      if (discountRow && discountEl) {
        if (Number(this.cartData.couponDiscount) > 0) {
          discountRow.style.display = "flex";
          discountEl.textContent = `-${UIState.formatINR(this.cartData.couponDiscount)}`;
        } else {
          discountRow.style.display = "none";
        }
      }
      if (deliveryEl) deliveryEl.textContent = Number(this.cartData.deliveryCharge) === 0 ? "FREE" : UIState.formatINR(this.cartData.deliveryCharge);
      if (totalEl) totalEl.textContent = UIState.formatINR(this.cartData.finalPayableAmount ?? this.cartData.totalAmount);
    } catch (err) {
      summaryContainer.innerHTML = `<div style="color: #EF4444; padding: 1rem;">Failed to load order summary: ${UIState.escapeHTML(err.message)}</div>`;
    }
  },

  initPaymentSelection() {
    const paymentOptions = document.querySelectorAll('input[name="payment-method"]');
    paymentOptions.forEach(opt => {
      opt.addEventListener("change", () => {
        document.querySelectorAll(".payment-method-card").forEach(c => c.classList.remove("active"));
        const parentCard = opt.closest(".payment-method-card");
        if (parentCard) parentCard.classList.add("active");
      });
    });
  },

  initCheckoutForm() {
    const form = document.getElementById("checkout-form");
    if (!form) return;

    form.addEventListener("submit", async (e) => {
      e.preventDefault();

      if (!this.cartData || !this.cartData.items || this.cartData.items.length === 0) {
        UIState.showToast("Your cart is empty. Please add items to proceed.", "warning", "bi-exclamation-triangle");
        return;
      }

      const paymentMethodRadio = document.querySelector('input[name="payment-method"]:checked');
      const paymentMethod = paymentMethodRadio ? paymentMethodRadio.value : "COD";
      if (paymentMethod !== "COD") {
        UIState.showToast("Online payments are disabled until payment gateway configuration is complete. Please select Cash on Delivery (COD).", "warning");
        return;
      }

      const submitBtn = document.getElementById("btn-place-order");
      submitBtn.disabled = true;
      const originalText = submitBtn.innerHTML;
      submitBtn.innerHTML = '<i class="bi bi-arrow-clockwise spin-icon"></i> Processing Order...';

      try {
        let addressId = this.selectedAddressId;

        if (!addressId || addressId === "NEW") {
          const recipientName = document.getElementById("ship-name").value.trim();
          const phoneNumber = document.getElementById("ship-phone").value.trim();
          const addressLine1 = document.getElementById("ship-address").value.trim();
          const city = document.getElementById("ship-city").value.trim();
          const state = document.getElementById("ship-state").value.trim();
          const postalCode = document.getElementById("ship-pincode").value.trim();

          if (!recipientName || !phoneNumber || !addressLine1 || !city || !state || !postalCode) {
            throw new Error("Please fill out all mandatory shipping address fields.");
          }
          if (!/^[6-9][0-9]{9}$/.test(phoneNumber)) {
            throw new Error("Please enter a valid 10-digit Indian mobile number (starts with 6-9).");
          }
          if (!/^[1-9][0-9]{5}$/.test(postalCode)) {
            throw new Error("Please enter a valid 6-digit PIN code.");
          }

          const createdAddress = await CustomerService.createAddress({
            recipientName,
            phoneNumber,
            addressLine1,
            city,
            state,
            postalCode,
            country: "India",
            addressType: "HOME",
            default: this.addresses.length === 0
          });
          addressId = createdAddress.id;
        }

        const notesEl = document.getElementById("ship-notes");
        const order = await OrderService.checkout({
          deliveryAddressId: addressId,
          paymentMethod: "COD",
          notes: notesEl ? notesEl.value.trim() : ""
        });

        // Initialize COD payment record on backend
        await OrderService.initiatePayment(order.id).catch(() => {});
        await CartService.fetchCart().catch(() => {});

        UIState.showToast("Cash on Delivery order placed successfully!", "success", "bi-check-circle-fill");
        setTimeout(() => {
          window.location.href = `tracking.html?orderId=${encodeURIComponent(order.id)}&success=true`;
        }, 700);
      } catch (err) {
        submitBtn.disabled = false;
        submitBtn.innerHTML = originalText;

        if (err && err.isUnauthorized) {
          UIState.showToast("Please sign in to place your order.", "warning", "bi-person-lock");
          setTimeout(() => { window.location.href = "login.html?redirect=checkout.html"; }, 1000);
        } else {
          UIState.showToast(err.message || "Failed to submit order.", "error", "bi-exclamation-triangle");
        }
      }
    });
  }
};

window.CheckoutPage = CheckoutPage;
