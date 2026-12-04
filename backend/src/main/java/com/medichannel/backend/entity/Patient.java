package com.medichannel.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "patients", schema = "public")
public class Patient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "full_name_ciphertext", nullable = false, columnDefinition = "text")
    private String fullNameCiphertext;

    @Column(name = "nic_ciphertext", columnDefinition = "text")
    private String nicCiphertext;

    @Column(name = "nic_hmac", length = 128, unique = true)
    private String nicHmac;

    @Column(name = "phone_ciphertext", columnDefinition = "text")
    private String phoneCiphertext;

    @Column(name = "address_ciphertext", columnDefinition = "text")
    private String addressCiphertext;

    @Column(name = "date_of_birth_ciphertext", columnDefinition = "text")
    private String dateOfBirthCiphertext;

    @Column(name = "gender_ciphertext", columnDefinition = "text")
    private String genderCiphertext;

    public Patient() {
    }

    public Long getId() {
        return id;
    }

    @JsonIgnore
    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    @JsonIgnore
    public String getFullNameCiphertext() {
        return fullNameCiphertext;
    }

    public void setFullNameCiphertext(String fullNameCiphertext) {
        this.fullNameCiphertext = fullNameCiphertext;
    }

    @JsonIgnore
    public String getNicCiphertext() {
        return nicCiphertext;
    }

    public void setNicCiphertext(String nicCiphertext) {
        this.nicCiphertext = nicCiphertext;
    }

    @JsonIgnore
    public String getNicHmac() {
        return nicHmac;
    }

    public void setNicHmac(String nicHmac) {
        this.nicHmac = nicHmac;
    }

    @JsonIgnore
    public String getPhoneCiphertext() {
        return phoneCiphertext;
    }

    public void setPhoneCiphertext(String phoneCiphertext) {
        this.phoneCiphertext = phoneCiphertext;
    }

    @JsonIgnore
    public String getAddressCiphertext() {
        return addressCiphertext;
    }

    public void setAddressCiphertext(String addressCiphertext) {
        this.addressCiphertext = addressCiphertext;
    }

    @JsonIgnore
    public String getDateOfBirthCiphertext() {
        return dateOfBirthCiphertext;
    }

    public void setDateOfBirthCiphertext(String dateOfBirthCiphertext) {
        this.dateOfBirthCiphertext = dateOfBirthCiphertext;
    }

    @JsonIgnore
    public String getGenderCiphertext() {
        return genderCiphertext;
    }

    public void setGenderCiphertext(String genderCiphertext) {
        this.genderCiphertext = genderCiphertext;
    }
}
