package practice.security;

import java.util.Collection;
import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import practice.entity.User;

public class CustomUserDetails implements UserDetails{

    private final User user;

    public CustomUserDetails(User user){
        this.user=user;
    }

    @Override
public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
}

    @Override
    public String getPassword(){
        return user.getPassword();
    } 

    @Override 
    public String getUsername(){
        return user.getEmail();
    }

     
    public Long getId(){
        return user.getId();
    }

    public User getUser() { return user; }

    public String getRole(){
        return user.getRole().name();
    }

    public Long getOrganizationId() { return user.getOrganization().getId(); }

    @Override 
    public boolean isEnabled(){
        return user.isEnabled();
    }

}
