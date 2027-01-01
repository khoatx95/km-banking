package com.kbi.console.adapter.in.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** The first page, and the page that replaces one with customer data after 15 minutes. */
@Controller
public class HomeController {
  @GetMapping({"/console", "/console/"})
  String home() {
    return "console/home";
  }

  @GetMapping("/console/cleared")
  String cleared() {
    return "console/cleared";
  }
}
