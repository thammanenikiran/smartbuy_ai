package com.smartbuy.dto.request;

public class CustomerPreferenceRequest {

    private String preferredCategories;
    private String preferredBrands;
    private boolean emailNotifications = true;
    private boolean smsNotifications = true;
    private boolean promotionalNotifications = false;

    public String getPreferredCategories() {
        return preferredCategories;
    }

    public void setPreferredCategories(String preferredCategories) {
        this.preferredCategories = preferredCategories;
    }

    public String getPreferredBrands() {
        return preferredBrands;
    }

    public void setPreferredBrands(String preferredBrands) {
        this.preferredBrands = preferredBrands;
    }

    public boolean isEmailNotifications() {
        return emailNotifications;
    }

    public void setEmailNotifications(boolean emailNotifications) {
        this.emailNotifications = emailNotifications;
    }

    public boolean isSmsNotifications() {
        return smsNotifications;
    }

    public void setSmsNotifications(boolean smsNotifications) {
        this.smsNotifications = smsNotifications;
    }

    public boolean isPromotionalNotifications() {
        return promotionalNotifications;
    }

    public void setPromotionalNotifications(boolean promotionalNotifications) {
        this.promotionalNotifications = promotionalNotifications;
    }
}
