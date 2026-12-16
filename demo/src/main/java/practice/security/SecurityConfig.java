package practice.security;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;

@Configuration
public class SecurityConfig {
    
    @Bean 
    public SecurityFilterChain filterChain(HttpSecurity http, DaoAuthenticationProvider daoAuthenticationProvider,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            @Value("${factoryops.diagnosis.service-token:}") String diagnosisServiceToken) throws Exception{
       
        
       
        http.csrf(csrf -> csrf.disable())
        .authorizeHttpRequests(authz -> authz
             .requestMatchers("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout",
                     "/api/v1/organizations/register", "/v3/api-docs/**", "/swagger-ui/**",
                     "/swagger-ui.html").permitAll()
            .requestMatchers("/", "/index.html", "/favicon.ico").permitAll()
            .requestMatchers("/api/admin/**").hasAuthority("ROLE_ADMIN")
            .requestMatchers("/api/v1/internal/diagnosis/**").hasAuthority("ROLE_DIAGNOSIS_SERVICE")
            .anyRequest().authenticated()
        )
        .authenticationProvider(daoAuthenticationProvider)
        .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        
        http.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        http.addFilterBefore(new DiagnosisServiceTokenFilter(diagnosisServiceToken),
                UsernamePasswordAuthenticationFilter.class);
        
        return http.build();
    }

    @Bean 
    public PasswordEncoder passwordEncoder(){
        return new BCryptPasswordEncoder();
    }

    @Bean 
    public DaoAuthenticationProvider authenticationProvider(
        CustomUserdetailService customUserdetailService ,
        PasswordEncoder passwordEncoder
    ){
        DaoAuthenticationProvider provider= new DaoAuthenticationProvider(customUserdetailService);

        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(DaoAuthenticationProvider daoAuthenticationProvider) {
        return new ProviderManager(daoAuthenticationProvider);
    }
}
