package br.com.samnat.synth;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.Assert;

@Configuration
class SecurityConfig {
    @Bean
    InMemoryUserDetailsManager admin(@Value("${synth.admin.username}") String username,
                                     @Value("${synth.admin.password}") String password) {
        Assert.hasText(username, "Defina ADMIN_USERNAME");
        Assert.hasText(password, "Defina ADMIN_PASSWORD");
        var user = User.withUsername(username)
                .password("{bcrypt}" + new BCryptPasswordEncoder().encode(password))
                .roles("ADMIN").build();
        return new InMemoryUserDetailsManager(user);
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/login", "/api/soundfonts",
                                "/soundfonts/**", "/amostras/**", "/icons/*.svg", "/*.svg", "/*.css", "/*.js").permitAll()
                        .requestMatchers(HttpMethod.POST, "/soundfonts/*/avaliar").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/soundfonts/**", "/amostras/**").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/", true).permitAll())
                .logout(logout -> logout.logoutSuccessUrl("/"))
                .build();
    }
}
