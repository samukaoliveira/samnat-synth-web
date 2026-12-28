package br.com.samnat.synth;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import software.amazon.awssdk.core.exception.SdkException;

@Controller
@RequestMapping("/admin")
class AdminController {
    private final Catalog catalog;

    AdminController(Catalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping({"/novo", "/{id}/editar"})
    String edit(@PathVariable(required = false) UUID id, Model model) {
        var form = id == null ? new SoundFontForm("", "", "", 0) : SoundFontForm.from(catalog.get(id));
        model.addAttribute("form", form);
        return editor(id, model);
    }

    private String editor(UUID id, Model model) {
        var categories = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        categories.addAll(List.of("Pianos", "Electric Pianos", "Organs", "Strings", "Pads", "Leads",
                "Bass", "Guitars", "Keys & Bells", "Brass", "Choir", "Drums", "Flutes", "Winds", "World", "FX"));
        categories.addAll(catalog.categories());
        model.addAttribute("categories", categories);
        model.addAttribute("id", id);
        if (id != null) model.addAttribute("samplePath", catalog.get(id).samplePath());
        return "editor";
    }

    @PostMapping({"/novo", "/{id}/editar"})
    String save(@PathVariable(required = false) UUID id, @Valid @ModelAttribute("form") SoundFontForm form,
                BindingResult errors, @RequestParam(required = false) MultipartFile arquivo,
                @RequestParam(required = false) MultipartFile amostra,
                @RequestParam(defaultValue = "false") boolean removerAmostra,
                Model model, RedirectAttributes flash) throws IOException {
        boolean selected = selected(arquivo);
        if ((!selected && id == null) || (selected && !Sf2Validator.valid(arquivo))) {
            errors.reject("arquivo", "Selecione um arquivo SoundFont válido com extensão .sf2.");
        }
        AudioSample sample = null;
        if (selected(amostra)) {
            if (removerAmostra) {
                errors.reject("amostra", "Escolha entre substituir e remover a amostra.");
            } else {
                try {
                    sample = AudioSample.parse(amostra);
                } catch (IllegalArgumentException e) {
                    errors.reject("amostra", e.getMessage());
                }
            }
        }
        if (errors.hasErrors()) return editor(id, model);
        try {
            catalog.save(id, form, arquivo, sample, removerAmostra);
        } catch (SdkException | UncheckedIOException e) {
            errors.reject("bucket", "Falha no envio ao bucket. Selecione o arquivo e tente novamente.");
            return editor(id, model);
        }
        flash.addFlashAttribute("message", id == null ? "Timbre publicado." : "Timbre atualizado.");
        return "redirect:/";
    }

    private boolean selected(MultipartFile part) {
        return part != null && (!part.isEmpty() ||
                (part.getOriginalFilename() != null && !part.getOriginalFilename().isBlank()));
    }

    @PostMapping("/{id}/excluir")
    String delete(@PathVariable UUID id, @RequestParam int versao, RedirectAttributes flash) {
        catalog.delete(id, versao);
        flash.addFlashAttribute("message", "Timbre excluído do catálogo.");
        return "redirect:/";
    }
}
