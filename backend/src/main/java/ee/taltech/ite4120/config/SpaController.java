package ee.taltech.ite4120.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SpaController {

	@GetMapping({"/", "/bloodbank/**"})
	public String application() {
		return "forward:/index.html";
	}
}
