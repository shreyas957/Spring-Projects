package com.shreyas;

import org.springframework.hateoas.Link;
import org.springframework.hateoas.Links;

import java.util.ArrayList;
import java.util.List;

public class HateoasLinks {
    private List<Link> links = new ArrayList<Link>();

    public void addLink(Link link) {
        links.add(link);
    }

}
