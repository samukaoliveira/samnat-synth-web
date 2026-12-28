package br.com.samnat.synth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpRange;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import software.amazon.awssdk.core.exception.SdkException;

@Controller
class PublicController {
    private final Catalog catalog;
    private final OracleBucket bucket;

    PublicController(Catalog catalog, OracleBucket bucket) {
        this.catalog = catalog;
        this.bucket = bucket;
    }

    private static final String COOKIE = "samnat_voter";

    @Value("${server.servlet.session.cookie.secure}")
    private boolean secureCookie;

    @GetMapping("/")
    String home(Model model, Principal principal, HttpServletResponse response,
                @CookieValue(name = COOKIE, required = false) String cookie) {
        UUID visitor;
        try {
            visitor = UUID.fromString(cookie == null ? "" : cookie);
            if (visitor.equals(Catalog.ANONYMOUS)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            visitor = UUID.randomUUID();
            response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, visitor.toString())
                    .httpOnly(true).secure(secureCookie).sameSite("Lax").path("/")
                    .maxAge(Duration.ofDays(365)).build().toString());
        }
        var fonts = catalog.list(visitor);
        model.addAttribute("admin", principal != null);
        model.addAttribute("fonts", fonts);
        model.addAttribute("categories", fonts.stream().collect(
                Collectors.groupingBy(SoundFont::categoria, TreeMap::new, Collectors.counting())));
        return "catalog";
    }

    @GetMapping("/login")
    String login(Principal principal) {
        return principal == null ? "login" : "redirect:/";
    }

    record Rating(double estrelas, long votos, int voto) {}

    @PostMapping("/soundfonts/{id}/avaliar")
    @ResponseBody
    Rating vote(@PathVariable UUID id, @RequestParam int estrelas, @CookieValue(COOKIE) UUID visitor) {
        var sf = catalog.vote(id, visitor, estrelas);
        return new Rating(sf.estrelas(), sf.votos(), sf.voto());
    }

    record Item(UUID id, String nome, String arquivo, String categoria, String descricao,
                double estrelas, long votos, long bytes, String amostra) {}

    @CrossOrigin
    @GetMapping("/api/soundfonts")
    @ResponseBody
    List<Item> api() {
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
        return catalog.list(Catalog.ANONYMOUS).stream()
                .map(sf -> new Item(sf.id(), sf.nome(), base + sf.downloadPath(), sf.categoria(),
                        sf.descricao(), sf.estrelas(), sf.votos(), sf.bytes(), sf.amostra() == null ? null : base + sf.samplePath()))
                .toList();
    }

    @CrossOrigin
    @GetMapping("/soundfonts/{file}.sf2")
    void download(@PathVariable UUID file, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        var sf = catalog.byFile(file);
        var filename = sf.nome().replaceAll("[^\\p{L}\\p{N} ._()-]", "_") + ".sf2";
        var disposition = ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build();
        stream(BucketFile.sf2(file), sf.bytes(), disposition, request, response);
    }

    @CrossOrigin
    @GetMapping("/amostras/{file}.{format}")
    void sample(@PathVariable UUID file, @PathVariable String format,
                HttpServletRequest request, HttpServletResponse response) throws IOException {
        var sf = catalog.bySample(file, format);
        stream(sf.sampleFile(), sf.amostraBytes(), ContentDisposition.inline().build(), request, response);
    }

    private void stream(BucketFile file, long size, ContentDisposition disposition,
                        HttpServletRequest request, HttpServletResponse response) throws IOException {
        long start = 0;
        long end = size - 1;
        String range = null;
        String header = request.getHeader(HttpHeaders.RANGE);
        if (header != null && "GET".equals(request.getMethod())) {
            try {
                var ranges = HttpRange.parseRanges(header);
                if (ranges.size() == 1) {
                    start = ranges.getFirst().getRangeStart(size);
                    end = ranges.getFirst().getRangeEnd(size);
                    if (start > end || start >= size) throw new IllegalArgumentException();
                    range = "bytes=" + start + "-" + end;
                }
            } catch (IllegalArgumentException e) {
                response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + size);
                response.setStatus(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE.value());
                return;
            }
        }
        try (var input = "HEAD".equals(request.getMethod()) ? null : bucket.download(file, range)) {
            response.setContentType(file.contentType());
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
            response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
            if (range != null) {
                response.setStatus(HttpStatus.PARTIAL_CONTENT.value());
                response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + size);
            }
            response.setContentLengthLong(end - start + 1);
            if (input != null) input.transferTo(response.getOutputStream());
        } catch (SdkException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }
}
