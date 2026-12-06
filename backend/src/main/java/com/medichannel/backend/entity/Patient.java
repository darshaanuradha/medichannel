package com.medichannel.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "patients", schema = "public")
public class Patient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @JsonIgnore
    @Column(name = "full_name_ciphertext", nullable = false, columnDefinition = "text")
    private String fullNameCiphertext;

    @JsonIgnore
    @Column(name = "nic_ciphertext", columnDefinition = "text")
    private String nicCiphertext;

    @JsonIgnore
    @Column(name = "nic_hmac", length = 128, unique = true)
    private String nicHmac;

    @JsonIgnore
    @Column(name = "phone_ciphertext", columnDefinition = "text")
    private String phoneCiphertext;

    @JsonIgnore
    @Column(name = "address_ciphertext", columnDefinition = "text")
    private String addressCiphertext;

    @JsonIgnore
    @Column(name = "date_of_birth_ciphertext", columnDefinition = "text")
    private String dateOfBirthCiphertext;

    @JsonIgnore
    @Column(name = "gender_ciphertext", columnDefinition = "text")
    private String genderCiphertext;

    public Patient() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getFullNameCiphertext() {
        return fullNameCiphertext;
    }

    public void setFullNameCiphertext(String fullNameCiphertext) {
        this.fullNameCiphertext = fullNameCiphertext;
    }

    public String getNicCiphertext() {
        return nicCiphertext;
    }

    public void setNicCiphertext(String nicCiphertext) {
        this.nicCiphertext = nicCiphertext;
    }

    public String getNicHmac() {
        return nicHmac;
    }

    public void setNicHmac(String nicHmac) {
        this.nicHmac = nicHmac;
    }

    public String getPhoneCiphertext() {
        return phoneCiphertext;
    }

    public void setPhoneCiphertext(String phoneCiphertext) {
        this.phoneCiphertext = phoneCiphertext;
    }

    public String getAddressCiphertext() {
        return addressCiphertext;
    }

    public void setAddressCiphertext(String addressCiphertext) {
        this.addressCiphertext = addressCiphertext;
    }

    public String getDateOfBirthCiphertext() {
        return dateOfBirthCiphertext;
    }

    public void setDateOfBirthCiphertext(String dateOfBirthCiphertext) {
        this.dateOfBirthCiphertext = dateOfBirthCiphertext;
    }

    public String getGenderCiphertext() {
        return genderCiphertext;
    }

    public void setGenderCiphertext(String genderCiphertext) {
        this.genderCiphertext = genderCiphertext;
    }
}
