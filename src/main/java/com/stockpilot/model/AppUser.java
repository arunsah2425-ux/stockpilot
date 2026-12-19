package com.stockpilot.model;

import jakarta.persistence.*;

/** Table: users — Owner/Staff login. Password is stored as a BCrypt hash, never plain text. */
@Entity
@Table(name = "users")
public class AppUser {

    public enum Role { OWNER, STAFF, DEMO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(nullable = false)
    private String password; // BCrypt hash

    // varchar (not a MySQL ENUM) so adding a new role later never breaks
    // existing databases. DataSeeder also alters old enum columns at startup.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "varchar(20)")
    private Role role;

    /** Optional profile photo link (/uploads/profiles/...). Null = show letter avatar. */
    @Column(length = 1000)
    private String photoUrl;

    public AppUser() { }

    public AppUser(String name, String email, String passwordHash, Role role) {
        this.name = name;
        this.email = email;
        this.password = passwordHash;
        this.role = role;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPassword() { return password; }
    public Role getRole() { return role; }
    public String getPhotoUrl() { return photoUrl; }
    public void setPhotoUrl(String photoUrl) { this.photoUrl = photoUrl; }
    public void setName(String name) { this.name = name; }
    public void setEmail(String email) { this.email = email; }
    public void setPassword(String passwordHash) { this.password = passwordHash; }
}
