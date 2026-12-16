package practice.Dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;


@Data  
@NoArgsConstructor 
@AllArgsConstructor 
public class authRequestDto {
    
    @NotBlank @Email @Size(max = 254)
    private String email;

    @NotBlank
    private String password;
    
}
