package com.menos.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.menos.model.*;
import com.menos.repo.*;
import com.menos.service.*;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Controller
public class TiendaController {

    private static final String DECOLECTA_TOKEN = "sk_22345.rSkJzbPp2P27EkcKLiCmLzZb891G9P6g";

    private final ProductoRepository pr;
    private final UsuarioRepository ur;
    private final PedidoRepository ped;
    private final Carrito carrito;
    private final CarritoService cs;
    private final PasswordEncoder enc;
    private final EmailService emailService;

    public TiendaController(ProductoRepository pr, UsuarioRepository ur, PedidoRepository ped,
                            Carrito c, CarritoService cs, PasswordEncoder enc, EmailService emailService) {
        this.pr = pr;
        this.ur = ur;
        this.ped = ped;
        this.carrito = c;
        this.cs = cs;
        this.enc = enc;
        this.emailService = emailService;
    }

    @GetMapping("/")
    public String inicio(@RequestParam(required = false) String cat, Model m) {
        List<Producto> productosDB;
        if (cat == null) {
            productosDB = pr.findAll();
        } else {
            productosDB = pr.findByCategoriaNombre(cat);
        }

        List<com.menos.dto.ProductoDTO> productosDTO = new ArrayList<>();
        for (Producto p : productosDB) {
            com.menos.dto.ProductoDTO dto = new com.menos.dto.ProductoDTO();
            dto.setId(p.getId());
            dto.setNombre(p.getNombre());
            dto.setDescripcion(p.getDescripcion());
            dto.setPrecio(p.getPrecio());
            dto.setCategoria(p.getCategoria().getNombre());
            dto.setStock(p.getStock());
            dto.setImagen(p.getImagen());
            dto.setEmoji(p.getEmoji());
            productosDTO.add(dto);
        }

        m.addAttribute("productos", productosDTO);
        m.addAttribute("cat", cat);

        List<String> categorias = new ArrayList<>();
        List<Producto> todosLosProductos = pr.findAll();
        for (Producto p : todosLosProductos) {
            String nombreCat = p.getCategoria().getNombre();
            if (!categorias.contains(nombreCat)) {
                categorias.add(nombreCat);
            }
        }
        m.addAttribute("categorias", categorias);

        return "index";
    }

    @GetMapping("/cesta")
    public String cesta(Model m) {
        m.addAttribute("lineas", cs.lineas());
        m.addAttribute("total", cs.total());
        return "cesta";
    }

    @PostMapping("/cesta/cambiar/{id}")
    public String cambiar(@PathVariable Long id, @RequestParam int delta, @RequestHeader(value = "Referer", required = false) String ref) {
        carrito.cambiar(id, delta);
        if (ref == null) {
            return "redirect:/cesta";
        } else {
            return "redirect:" + ref;
        }
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/registro")
    public String registro() {
        return "registro";
    }

    @PostMapping("/registro")
    public String registrar(
            @RequestParam(required = false) String dni,
            @RequestParam String nombre,
            @RequestParam String email,
            @RequestParam String password,
            Model m) {

        Optional<Usuario> opt = ur.findByEmail(email.trim());
        if (opt.isPresent()) {
            m.addAttribute("error", "Ese correo ya tiene una cuenta.");
            return "registro";
        }

        String token = UUID.randomUUID().toString();

        Usuario u = new Usuario();
        if (dni != null && !dni.isBlank()) {
            u.setDni(dni.trim());
        }
        u.setNombre(nombre.trim());
        u.setEmail(email.trim());
        u.setPassword(enc.encode(password));
        u.setRol("CLIENTE");
        u.setActivo(false);
        u.setTokenVerificacion(token);

        ur.save(u);
        emailService.enviarCorreoConfirmacion(u.getEmail(), u.getNombre(), token);

        return "redirect:/login?registrado";
    }

    @GetMapping("/confirmar")
    public String confirmarCuenta(@RequestParam("token") String token) {
        Usuario usuario = ur.findByTokenVerificacion(token).orElse(null);
        if (usuario != null) {
            usuario.setActivo(true);
            usuario.setTokenVerificacion(null);
            ur.save(usuario);
            return "redirect:/login?verificado=true";
        }
        return "redirect:/login?errorToken=true";
    }

    @GetMapping("/mis-compras")
    public String mis(Principal p, Model m) {
        Optional<Usuario> optUsuario = ur.findByEmail(p.getName());

        if (optUsuario.isPresent()) {
            Usuario u = optUsuario.get();
            List<Pedido> pedidos = ped.findByUsuarioOrderByFechaDesc(u);
            m.addAttribute("pedidos", pedidos);
        } else {
            m.addAttribute("pedidos", new ArrayList<>());
        }

        return "mis-compras";
    }

    // API 1: Consulta RENIEC DNI mediante Decolecta
    @GetMapping("/api/dni/{numero}")
    @ResponseBody
    public ResponseEntity<String> consultarDni(@PathVariable String numero) {
        String url = "https://api.decolecta.com/v1/reniec/dni?numero=" + numero;

        RestTemplate restTemplate = new RestTemplate();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(DECOLECTA_TOKEN);
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> entity = new HttpEntity<>(headers);

        try {
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(response.getBody());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"error\": \"DNI no encontrado\"}");
        }
    }

    // API 2: Tipo de cambio USD/PEN en tiempo real (SUNAT vía Decolecta con respaldo ExchangeRate API)
    @GetMapping("/api/tipo-cambio")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> obtenerTipoCambio() {
        RestTemplate restTemplate = new RestTemplate();
        ObjectMapper mapper = new ObjectMapper();
        Map<String, Object> resultado = new LinkedHashMap<>();

        // Intento 1: Decolecta SUNAT
        try {
            String url = "https://api.decolecta.com/v1/tipo-cambio/sunat";
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(DECOLECTA_TOKEN);
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> entity = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            JsonNode root = mapper.readTree(response.getBody());

            double venta = 0.0;
            if (root.has("sell_price")) {
                venta = root.get("sell_price").asDouble();
            } else if (root.has("precioVenta")) {
                venta = root.get("precioVenta").asDouble();
            } else if (root.has("venta")) {
                venta = root.get("venta").asDouble();
            }

            if (venta > 0) {
                resultado.put("monedaBase", "USD");
                resultado.put("monedaDestino", "PEN");
                resultado.put("venta", venta);
                resultado.put("fuente", "SUNAT (Decolecta)");
                return ResponseEntity.ok(resultado);
            }
        } catch (Exception ignored) {
            // Si falla Decolecta SUNAT, usa el respaldo público
        }

        // Intento 2 (Respaldo): ExchangeRate API pública (sin llave requerida)
        try {
            String fallbackUrl = "https://open.er-api.com/v6/latest/USD";
            ResponseEntity<String> response = restTemplate.getForEntity(fallbackUrl, String.class);
            JsonNode root = mapper.readTree(response.getBody());
            double venta = root.path("rates").path("PEN").asDouble(0.0);

            if (venta > 0) {
                resultado.put("monedaBase", "USD");
                resultado.put("monedaDestino", "PEN");
                resultado.put("venta", venta);
                resultado.put("fuente", "ExchangeRate API");
                return ResponseEntity.ok(resultado);
            }
        } catch (Exception ignored) {
        }

        resultado.put("error", "No se pudo obtener el tipo de cambio en este momento");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(resultado);
    }
}
