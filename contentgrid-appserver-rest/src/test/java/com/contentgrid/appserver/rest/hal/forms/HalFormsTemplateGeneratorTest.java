package com.contentgrid.appserver.rest.hal.forms;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.MultivalueAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.fixtures.ModelTestFixtures;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.openapi.model.rest.body.ContentPresence;
import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.AttributeSearchFilter.Operation;
import com.contentgrid.appserver.application.model.sortable.SortableField;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.application.model.values.AttributeName;
import com.contentgrid.appserver.application.model.values.ColumnName;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.application.model.values.FilterName;
import com.contentgrid.appserver.application.model.values.LinkName;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.application.model.values.SortableName;
import com.contentgrid.appserver.application.model.values.TableName;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.RelationIdentity;
import com.contentgrid.appserver.rest.EncodedCursorPaginationHandlerMethodArgumentResolver;
import com.contentgrid.appserver.rest.entity.assembler.ItemTemplateActions;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.hateoas.mediatype.hal.forms.HalFormsOptions;
import org.springframework.hateoas.mediatype.hal.forms.HalFormsOptions.Inline;
import org.springframework.hateoas.mediatype.hal.forms.HalFormsOptions.Remote;
import org.springframework.hateoas.mediatype.html.HtmlInputType;
import org.springframework.hateoas.server.mvc.WebMvcLinkBuilderFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

class HalFormsTemplateGeneratorTest {

    private static final EntityId ENTITY_ID = EntityId.of(UUID.randomUUID());

    HalFormsTemplateGenerator generator = createGenerator(ModelTestFixtures.APPLICATION);

    private static HalFormsTemplateGenerator createGenerator(Application application) {
        return new HalFormsTemplateGenerator(application, UserLocales.defaults(), new LinkFactoryProvider(
                application,
                UserLocales.defaults(),
                new WebMvcLinkBuilderFactory()
        ));
    }

    @Test
    void generateCreateTemplate() {
        var template = generator.generateCreateTemplate(ModelTestFixtures.INVOICE.getName());

        assertThat(template.getProperties()).satisfiesExactly(
                number -> {
                    assertThat(number.getName()).isEqualTo("number");
                    assertThat(number.isReadOnly()).isFalse();
                    assertThat(number.isRequired()).isTrue();
                    assertThat(number.getRegex()).isEqualTo("[0-9]+");
                    assertThat(number.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                amount -> {
                    assertThat(amount.getName()).isEqualTo("amount");
                    assertThat(amount.isReadOnly()).isFalse();
                    assertThat(amount.isRequired()).isTrue();
                    assertThat(amount.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                received -> {
                    assertThat(received.getName()).isEqualTo("received");
                    assertThat(received.isReadOnly()).isFalse();
                    assertThat(received.isRequired()).isFalse();
                    assertThat(received.getType()).isEqualTo("date");
                },
                payBefore -> {
                    assertThat(payBefore.getName()).isEqualTo("pay_before");
                    assertThat(payBefore.isReadOnly()).isFalse();
                    assertThat(payBefore.isRequired()).isFalse();
                    assertThat(payBefore.getType()).isEqualTo("date");
                },
                payTimestamp -> {
                    assertThat(payTimestamp.getName()).isEqualTo("pay_timestamp");
                    assertThat(payTimestamp.isReadOnly()).isFalse();
                    assertThat(payTimestamp.isRequired()).isFalse();
                    assertThat(payTimestamp.getType()).isEqualTo("datetime");
                },
                paid -> {
                    assertThat(paid.getName()).isEqualTo("is_paid");
                    assertThat(paid.isReadOnly()).isFalse();
                    assertThat(paid.isRequired()).isFalse();
                    assertThat(paid.getType()).isEqualTo(HtmlInputType.CHECKBOX_VALUE);
                },
                confidentiality -> {
                    assertThat(confidentiality.getName()).isEqualTo("confidentiality");
                    assertThat(confidentiality.isReadOnly()).isFalse();
                    assertThat(confidentiality.isRequired()).isTrue();
                    assertThat(confidentiality.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(confidentiality.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("public"),
                                value2 -> assertThat(value2).isEqualTo("confidential"),
                                value3 -> assertThat(value3).isEqualTo("secret")
                        );
                        assertThat(options.getMinItems()).isOne();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                labels -> {
                    assertThat(labels.getName()).isEqualTo("labels");
                    assertThat(labels.isReadOnly()).isFalse();
                    assertThat(labels.isRequired()).isFalse();
                    assertThat(labels.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(labels.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("urgent"),
                                value2 -> assertThat(value2).isEqualTo("review")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isEqualTo(MultivalueAttribute.MAX_ELEMENTS);
                    });
                },
                content -> {
                    assertThat(content.getName()).isEqualTo("content");
                    assertThat(content.isReadOnly()).isFalse();
                    assertThat(content.isRequired()).isFalse();
                    assertThat(content.getType()).isEqualTo(HtmlInputType.FILE_VALUE);
                },
                customer -> {
                    assertThat(customer.getName()).isEqualTo("customer");
                    assertThat(customer.isReadOnly()).isFalse();
                    assertThat(customer.isRequired()).isTrue();
                    assertThat(customer.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                    assertThat(customer.getOptions()).isInstanceOfSatisfying(HalFormsOptions.Remote.class, options -> {
                        assertThat(options.getLink().getHref()).isEqualTo("/persons");
                        assertThat(options.getMinItems()).isOne();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                previous -> {
                    assertThat(previous.getName()).isEqualTo("previous_invoice");
                    assertThat(previous.isReadOnly()).isFalse();
                    assertThat(previous.isRequired()).isFalse();
                    assertThat(previous.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                    assertThat(previous.getOptions()).isInstanceOfSatisfying(HalFormsOptions.Remote.class, options -> {
                        assertThat(options.getLink().getHref()).isEqualTo("/invoices");
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                next -> {
                    assertThat(next.getName()).isEqualTo("next_invoice");
                    assertThat(next.isReadOnly()).isFalse();
                    assertThat(next.isRequired()).isFalse();
                    assertThat(next.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                    assertThat(next.getOptions()).isInstanceOfSatisfying(HalFormsOptions.Remote.class, options -> {
                        assertThat(options.getLink().getHref()).isEqualTo("/invoices");
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                products -> {
                    assertThat(products.getName()).isEqualTo("products");
                    assertThat(products.isReadOnly()).isFalse();
                    assertThat(products.isRequired()).isFalse();
                    assertThat(products.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                    assertThat(products.getOptions()).isInstanceOfSatisfying(HalFormsOptions.Remote.class, options -> {
                        assertThat(options.getLink().getHref()).isEqualTo("/products");
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isNull();
                    });
                }
        );

        assertThat(template.getContentType()).isEqualTo(MediaType.MULTIPART_FORM_DATA_VALUE);
    }

    @Test
    void generateCreateTemplate_noContent() {
        var template = generator.generateCreateTemplate(ModelTestFixtures.PERSON.getName());

        assertThat(template.getProperties()).satisfiesExactly(
                name -> {
                    assertThat(name.getName()).isEqualTo("name");
                    assertThat(name.getPrompt()).isEqualTo("Full name");
                    assertThat(name.isReadOnly()).isFalse();
                    assertThat(name.isRequired()).isTrue();
                    assertThat(name.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                vat -> {
                    assertThat(vat.getName()).isEqualTo("vat");
                    assertThat(vat.getPrompt()).isEqualTo("VAT number");
                    assertThat(vat.isReadOnly()).isFalse();
                    assertThat(vat.isRequired()).isTrue();
                    assertThat(vat.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                age -> {
                    assertThat(age.getName()).isEqualTo("age");
                    assertThat(age.getPrompt()).isEqualTo("age");
                    assertThat(age.isReadOnly()).isFalse();
                    assertThat(age.isRequired()).isFalse();
                    assertThat(age.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                gender -> {
                    assertThat(gender.getName()).isEqualTo("gender");
                    assertThat(gender.getPrompt()).isEqualTo("gender");
                    assertThat(gender.isReadOnly()).isFalse();
                    assertThat(gender.isRequired()).isFalse();
                    assertThat(gender.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(gender.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("female"),
                                value2 -> assertThat(value2).isEqualTo("male")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                tags -> {
                    assertThat(tags.getName()).isEqualTo("tags");
                    assertThat(tags.getPrompt()).isEqualTo("Tags");
                    assertThat(tags.isReadOnly()).isFalse();
                    // A multi-value attribute can always be omitted (a missing value is the empty set)
                    assertThat(tags.isRequired()).isFalse();
                    assertThat(tags.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    // The options without a value list mark the property as multi-valued free text
                    assertThat(tags.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).isNullOrEmpty();
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isEqualTo(MultivalueAttribute.MAX_ELEMENTS);
                    });
                },
                invoices -> {
                    assertThat(invoices.getName()).isEqualTo("invoices");
                    assertThat(invoices.isReadOnly()).isFalse();
                    assertThat(invoices.isRequired()).isFalse();
                    assertThat(invoices.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                    assertThat(invoices.getOptions()).isInstanceOfSatisfying(Remote.class, options -> {
                        assertThat(options.getLink().getHref()).isEqualTo("/invoices");
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isNull();
                    });
                },
                friends -> {
                    assertThat(friends.getName()).isEqualTo("friends");
                    assertThat(friends.isReadOnly()).isFalse();
                    assertThat(friends.isRequired()).isFalse();
                    assertThat(friends.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                    assertThat(friends.getOptions()).isInstanceOfSatisfying(Remote.class, options -> {
                        assertThat(options.getLink().getHref()).isEqualTo("/persons");
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isNull();
                    });
                },
                children -> {
                    assertThat(children.getName()).isEqualTo("children");
                    assertThat(children.isReadOnly()).isFalse();
                    assertThat(children.isRequired()).isFalse();
                    assertThat(children.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                    assertThat(children.getOptions()).isInstanceOfSatisfying(Remote.class, options -> {
                        assertThat(options.getLink().getHref()).isEqualTo("/persons");
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isNull();
                    });
                },
                parent -> {
                    assertThat(parent.getName()).isEqualTo("parent");
                    assertThat(parent.getPrompt()).isEqualTo("Parent");
                    assertThat(parent.isReadOnly()).isFalse();
                    assertThat(parent.isRequired()).isFalse();
                    assertThat(parent.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                    assertThat(parent.getOptions()).isInstanceOfSatisfying(Remote.class, options -> {
                        assertThat(options.getLink().getHref()).isEqualTo("/persons");
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                }
        );

        // No File input; use JSON for mediatype
        assertThat(template.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
    }

    @Test
    void generateUpdateTemplate() {
        var template = generator.generateUpdateTemplate(ModelTestFixtures.INVOICE.getName(), ContentPresence.ALWAYS);

        assertThat(template.getProperties()).satisfiesExactly(
                number -> {
                    assertThat(number.getName()).isEqualTo("number");
                    assertThat(number.isReadOnly()).isFalse();
                    assertThat(number.isRequired()).isTrue();
                    assertThat(number.getRegex()).isEqualTo("[0-9]+");
                    assertThat(number.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                amount -> {
                    assertThat(amount.getName()).isEqualTo("amount");
                    assertThat(amount.isReadOnly()).isFalse();
                    assertThat(amount.isRequired()).isTrue();
                    assertThat(amount.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                received -> {
                    assertThat(received.getName()).isEqualTo("received");
                    assertThat(received.isReadOnly()).isFalse();
                    assertThat(received.isRequired()).isFalse();
                    assertThat(received.getType()).isEqualTo("date");
                },
                payBefore -> {
                    assertThat(payBefore.getName()).isEqualTo("pay_before");
                    assertThat(payBefore.isReadOnly()).isFalse();
                    assertThat(payBefore.isRequired()).isFalse();
                    assertThat(payBefore.getType()).isEqualTo("date");
                },
                payTimestamp -> {
                    assertThat(payTimestamp.getName()).isEqualTo("pay_timestamp");
                    assertThat(payTimestamp.isReadOnly()).isFalse();
                    assertThat(payTimestamp.isRequired()).isFalse();
                    assertThat(payTimestamp.getType()).isEqualTo("datetime");
                },
                paid -> {
                    assertThat(paid.getName()).isEqualTo("is_paid");
                    assertThat(paid.isReadOnly()).isFalse();
                    assertThat(paid.isRequired()).isFalse();
                    assertThat(paid.getType()).isEqualTo(HtmlInputType.CHECKBOX_VALUE);
                },
                confidentiality -> {
                    assertThat(confidentiality.getName()).isEqualTo("confidentiality");
                    assertThat(confidentiality.isReadOnly()).isFalse();
                    assertThat(confidentiality.isRequired()).isTrue();
                    assertThat(confidentiality.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(confidentiality.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("public"),
                                value2 -> assertThat(value2).isEqualTo("confidential"),
                                value3 -> assertThat(value3).isEqualTo("secret")
                        );
                        assertThat(options.getMinItems()).isOne();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                labels -> {
                    assertThat(labels.getName()).isEqualTo("labels");
                    assertThat(labels.isReadOnly()).isFalse();
                    assertThat(labels.isRequired()).isFalse();
                    assertThat(labels.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(labels.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("urgent"),
                                value2 -> assertThat(value2).isEqualTo("review")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isEqualTo(MultivalueAttribute.MAX_ELEMENTS);
                    });
                },
                contentFilename -> {
                    assertThat(contentFilename.getName()).isEqualTo("content.filename");
                    assertThat(contentFilename.getPrompt()).isEqualTo("content: Filename");
                    assertThat(contentFilename.isReadOnly()).isFalse();
                    assertThat(contentFilename.isRequired()).isFalse();
                    assertThat(contentFilename.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                contentMimetype -> {
                    assertThat(contentMimetype.getName()).isEqualTo("content.mimetype");
                    assertThat(contentMimetype.getPrompt()).isEqualTo("content: Mimetype");
                    assertThat(contentMimetype.isReadOnly()).isFalse();
                    assertThat(contentMimetype.isRequired()).isFalse();
                    assertThat(contentMimetype.getRegex()).hasSizeGreaterThan(10).hasSizeLessThan(1024); // Ensure that we're sending the correct regex, but not multiple kilobytes of data
                    assertThat(contentMimetype.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                }
        );

        assertThat(template.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
    }

    @Test
    void generateUpdateTemplate_excludeContent() {
        var template = generator.generateUpdateTemplate(ModelTestFixtures.INVOICE.getName(), attributePath -> !"content".equals(attributePath.getFirst().getValue()));

        assertThat(template.getProperties())
                .extracting(HalFormsProperty::getName)
                .containsExactly("number", "amount", "received", "pay_before", "pay_timestamp", "is_paid",
                        "confidentiality", "labels");
    }

    @Test
    void generateSearchTemplate() {
        var template = generator.generateSearchTemplate(ModelTestFixtures.INVOICE.getName());

        assertThat(template.getProperties()).allSatisfy(property -> {
            assertThat(property.isRequired()).isFalse();
            assertThat(property.isReadOnly()).isFalse();
        });
        assertThat(template.getProperties()).satisfiesExactly(
                number -> {
                    assertThat(number.getName()).isEqualTo("number");
                    assertThat(number.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(number.getRegex()).isEqualTo("[0-9]+");
                },
                amount -> {
                    assertThat(amount.getName()).isEqualTo("amount");
                    assertThat(amount.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                amountGt -> {
                    assertThat(amountGt.getName()).isEqualTo("amount~gt");
                    assertThat(amountGt.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                amountGte -> {
                    assertThat(amountGte.getName()).isEqualTo("amount~gte");
                    assertThat(amountGte.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                amountLt -> {
                    assertThat(amountLt.getName()).isEqualTo("amount~lt");
                    assertThat(amountLt.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                amountLte -> {
                    assertThat(amountLte.getName()).isEqualTo("amount~lte");
                    assertThat(amountLte.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                receivedAfter -> {
                    assertThat(receivedAfter.getName()).isEqualTo("received~after");
                    assertThat(receivedAfter.getType()).isEqualTo("date");
                },
                receivedBefore -> {
                    assertThat(receivedBefore.getName()).isEqualTo("received~before");
                    assertThat(receivedBefore.getType()).isEqualTo("date");
                },
                receivedFrom -> {
                    assertThat(receivedFrom.getName()).isEqualTo("received~from");
                    assertThat(receivedFrom.getType()).isEqualTo("date");
                },
                receivedTo -> {
                    assertThat(receivedTo.getName()).isEqualTo("received~to");
                    assertThat(receivedTo.getType()).isEqualTo("date");
                },
                payBeforeAfter -> {
                    assertThat(payBeforeAfter.getName()).isEqualTo("pay_before~after");
                    assertThat(payBeforeAfter.getType()).isEqualTo("date");
                },
                payBeforeBefore -> {
                    assertThat(payBeforeBefore.getName()).isEqualTo("pay_before~before");
                    assertThat(payBeforeBefore.getType()).isEqualTo("date");
                },
                payBeforeFrom -> {
                    assertThat(payBeforeFrom.getName()).isEqualTo("pay_before~from");
                    assertThat(payBeforeFrom.getType()).isEqualTo("date");
                },
                payBeforeTo -> {
                    assertThat(payBeforeTo.getName()).isEqualTo("pay_before~to");
                    assertThat(payBeforeTo.getType()).isEqualTo("date");
                },
                payTimestampAfter -> {
                    assertThat(payTimestampAfter.getName()).isEqualTo("pay_timestamp~after");
                    assertThat(payTimestampAfter.getType()).isEqualTo("datetime");
                },
                payTimestampBefore -> {
                    assertThat(payTimestampBefore.getName()).isEqualTo("pay_timestamp~before");
                    assertThat(payTimestampBefore.getType()).isEqualTo("datetime");
                },
                confidentiality -> {
                    assertThat(confidentiality.getName()).isEqualTo("confidentiality");
                    assertThat(confidentiality.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(confidentiality.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("public"),
                                value2 -> assertThat(value2).isEqualTo("confidential"),
                                value3 -> assertThat(value3).isEqualTo("secret")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                customerName -> {
                    assertThat(customerName.getName()).isEqualTo("customer.name~prefix");
                    assertThat(customerName.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                customerVat -> {
                    assertThat(customerVat.getName()).isEqualTo("customer.vat");
                    assertThat(customerVat.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                previousNumber -> {
                    assertThat(previousNumber.getName()).isEqualTo("previous_invoice.number");
                    assertThat(previousNumber.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(previousNumber.getRegex()).isEqualTo("[0-9]+");
                },
                previousConfidentiality -> {
                    assertThat(previousConfidentiality.getName()).isEqualTo("previous_invoice.confidentiality");
                    assertThat(previousConfidentiality.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(previousConfidentiality.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("public"),
                                value2 -> assertThat(value2).isEqualTo("confidential"),
                                value3 -> assertThat(value3).isEqualTo("secret")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                nextNumber -> {
                    assertThat(nextNumber.getName()).isEqualTo("next_invoice.number");
                    assertThat(nextNumber.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(nextNumber.getRegex()).isEqualTo("[0-9]+");
                },
                nextConfidentiality -> {
                    assertThat(nextConfidentiality.getName()).isEqualTo("next_invoice.confidentiality");
                    assertThat(nextConfidentiality.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(nextConfidentiality.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("public"),
                                value2 -> assertThat(value2).isEqualTo("confidential"),
                                value3 -> assertThat(value3).isEqualTo("secret")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                productsName -> {
                    assertThat(productsName.getName()).isEqualTo("products.code");
                    assertThat(productsName.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                labels -> {
                    assertThat(labels.getName()).isEqualTo("labels");
                    assertThat(labels.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(labels.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("urgent"),
                                value2 -> assertThat(value2).isEqualTo("review")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                sort -> {
                    assertThat(sort.getName()).isEqualTo(EncodedCursorPaginationHandlerMethodArgumentResolver.SORT_NAME);
                    assertThat(sort.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(sort.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactly(
                                numberAsc -> assertThat(numberAsc.toString())
                                        .contains("value=number,asc")
                                        // number is a text field, so it's alphabetical ordering
                                        .contains("prompt=number A→Z")
                                        .contains("property=number")
                                        .contains("direction=asc"),
                                numberDesc -> assertThat(numberDesc.toString())
                                        .contains("value=number,desc")
                                        .contains("prompt=number Z→A")
                                        .contains("property=number")
                                        .contains("direction=desc"),
                                amountAsc -> assertThat(amountAsc.toString())
                                        .contains("value=amount,asc")
                                        .contains("prompt=amount 0→9")
                                        .contains("property=amount")
                                        .contains("direction=asc"),
                                amountDesc -> assertThat(amountDesc.toString())
                                        .contains("value=amount,desc")
                                        .contains("prompt=amount 9→0")
                                        .contains("property=amount")
                                        .contains("direction=desc"),
                                paidAsc -> assertThat(paidAsc.toString())
                                        .contains("value=is_paid,asc")
                                        .contains("prompt=paid ascending")
                                        .contains("property=is_paid")
                                        .contains("direction=asc"),
                                paidDesc -> assertThat(paidDesc.toString())
                                        .contains("value=is_paid,desc")
                                        .contains("prompt=paid descending")
                                        .contains("property=is_paid")
                                        .contains("direction=desc"),
                                confidentialityAsc -> assertThat(confidentialityAsc.toString())
                                        .contains("value=confidentiality,asc")
                                        .contains("prompt=confidentiality A→Z")
                                        .contains("property=confidentiality")
                                        .contains("direction=asc"),
                                confidentialityDesc -> assertThat(confidentialityDesc.toString())
                                        .contains("value=confidentiality,desc")
                                        .contains("prompt=confidentiality Z→A")
                                        .contains("property=confidentiality")
                                        .contains("direction=desc")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isNull();
                    });
                }
        );

        assertThat(template.getContentType()).isNull();
    }

    @Test
    void generateSearchTemplate_toManyRelations() {
        var template = generator.generateSearchTemplate(ModelTestFixtures.PERSON.getName());

        assertThat(template.getProperties()).allSatisfy(property -> {
            assertThat(property.isRequired()).isFalse();
            assertThat(property.isReadOnly()).isFalse();
        });
        assertThat(template.getProperties()).satisfiesExactly(
                name -> {
                    assertThat(name.getName()).isEqualTo("name~prefix");
                    assertThat(name.getPrompt()).isEqualTo("Name starts with");
                    assertThat(name.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                tags -> {
                    assertThat(tags.getName()).isEqualTo("tags");
                    assertThat(tags.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(tags.getOptions()).isNull();
                },
                vat -> {
                    assertThat(vat.getName()).isEqualTo("vat");
                    assertThat(vat.getPrompt()).isEqualTo("vat");
                    assertThat(vat.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                friendsName -> {
                    assertThat(friendsName.getName()).isEqualTo("friends.name~prefix");
                    assertThat(friendsName.getPrompt()).isEqualTo("Has a friend with name");
                    assertThat(friendsName.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                friendsVat -> {
                    assertThat(friendsVat.getName()).isEqualTo("friends.vat");
                    assertThat(friendsVat.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                parent -> {
                    assertThat(parent.getName()).isEqualTo("parent");
                    assertThat(parent.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                },
                invoicesNumber -> {
                    assertThat(invoicesNumber.getName()).isEqualTo("invoices.number");
                    assertThat(invoicesNumber.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(invoicesNumber.getRegex()).isEqualTo("[0-9]+");
                },
                invoicesConfidentiality -> {
                    assertThat(invoicesConfidentiality.getName()).isEqualTo("invoices.confidentiality");
                    assertThat(invoicesConfidentiality.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(invoicesConfidentiality.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactlyInAnyOrder(
                                value1 -> assertThat(value1).isEqualTo("public"),
                                value2 -> assertThat(value2).isEqualTo("confidential"),
                                value3 -> assertThat(value3).isEqualTo("secret")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isOne();
                    });
                },
                invoicesAmount -> {
                    assertThat(invoicesAmount.getName()).isEqualTo("invoices.amount");
                    assertThat(invoicesAmount.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                invoicesAmountGt -> {
                    assertThat(invoicesAmountGt.getName()).isEqualTo("invoices.amount~gt");
                    assertThat(invoicesAmountGt.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                invoicesAmountGte -> {
                    assertThat(invoicesAmountGte.getName()).isEqualTo("invoices.amount~gte");
                    assertThat(invoicesAmountGte.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                invoicesAmountLt -> {
                    assertThat(invoicesAmountLt.getName()).isEqualTo("invoices.amount~lt");
                    assertThat(invoicesAmountLt.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                invoicesAmountLte -> {
                    assertThat(invoicesAmountLte.getName()).isEqualTo("invoices.amount~lte");
                    assertThat(invoicesAmountLte.getType()).isEqualTo(HtmlInputType.NUMBER_VALUE);
                },
                invoicesReceivedAfter -> {
                    assertThat(invoicesReceivedAfter.getName()).isEqualTo("invoices.received~after");
                    assertThat(invoicesReceivedAfter.getType()).isEqualTo("date");
                },
                invoicesReceivedBefore -> {
                    assertThat(invoicesReceivedBefore.getName()).isEqualTo("invoices.received~before");
                    assertThat(invoicesReceivedBefore.getType()).isEqualTo("date");
                },
                invoicesReceivedFrom -> {
                    assertThat(invoicesReceivedFrom.getName()).isEqualTo("invoices.received~from");
                    assertThat(invoicesReceivedFrom.getType()).isEqualTo("date");
                },
                invoicesReceivedTo -> {
                    assertThat(invoicesReceivedTo.getName()).isEqualTo("invoices.received~to");
                    assertThat(invoicesReceivedTo.getType()).isEqualTo("date");
                },
                invoicesPayBeforeAfter -> {
                    assertThat(invoicesPayBeforeAfter.getName()).isEqualTo("invoices.pay_before~after");
                    assertThat(invoicesPayBeforeAfter.getType()).isEqualTo("date");
                },
                invoicesPayBeforeBefore -> {
                    assertThat(invoicesPayBeforeBefore.getName()).isEqualTo("invoices.pay_before~before");
                    assertThat(invoicesPayBeforeBefore.getType()).isEqualTo("date");
                },
                invoicesPayBeforeFrom -> {
                    assertThat(invoicesPayBeforeFrom.getName()).isEqualTo("invoices.pay_before~from");
                    assertThat(invoicesPayBeforeFrom.getType()).isEqualTo("date");
                },
                invoicesPayBeforeTo -> {
                    assertThat(invoicesPayBeforeTo.getName()).isEqualTo("invoices.pay_before~to");
                    assertThat(invoicesPayBeforeTo.getType()).isEqualTo("date");
                },
                invoicesPayTimestampAfter -> {
                    assertThat(invoicesPayTimestampAfter.getName()).isEqualTo("invoices.pay_timestamp~after");
                    assertThat(invoicesPayTimestampAfter.getType()).isEqualTo("datetime");
                },
                invoicesPayTimestampBefore -> {
                    assertThat(invoicesPayTimestampBefore.getName()).isEqualTo("invoices.pay_timestamp~before");
                    assertThat(invoicesPayTimestampBefore.getType()).isEqualTo("datetime");
                },
                sort -> {
                    assertThat(sort.getName()).isEqualTo(EncodedCursorPaginationHandlerMethodArgumentResolver.SORT_NAME);
                    assertThat(sort.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
                    assertThat(sort.getOptions()).isInstanceOfSatisfying(Inline.class, options -> {
                        assertThat(options.getInline()).satisfiesExactly(
                                vatAsc -> assertThat(vatAsc.toString())
                                        .contains("value=vat,asc")
                                        .contains("property=vat")
                                        .contains("direction=asc"),
                                vatDesc -> assertThat(vatDesc.toString())
                                        .contains("value=vat,desc")
                                        .contains("property=vat")
                                        .contains("direction=desc"),
                                nameAsc -> assertThat(nameAsc.toString())
                                        .contains("value=name,asc")
                                        .contains("property=name")
                                        .contains("direction=asc"),
                                nameDesc -> assertThat(nameDesc.toString())
                                        .contains("value=name,desc")
                                        .contains("property=name")
                                        .contains("direction=desc")
                        );
                        assertThat(options.getMinItems()).isZero();
                        assertThat(options.getMaxItems()).isNull();
                    });
                }
        );

        assertThat(template.getContentType()).isNull();
    }

    @Test
    void generateSearchTemplate_noSortableFields() {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("one"))
                        .column(ColumnName.of("one"))
                        .type(Type.TEXT)
                        .build())
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("two"))
                        .column(ColumnName.of("two"))
                        .type(Type.TEXT)
                        .build())
                .searchFilter(AttributeSearchFilter.builder()
                        .operation(Operation.PREFIX)
                        .name(FilterName.of("one~prefix"))
                        .attributePath(PropertyPath.toAttribute(AttributeName.of("one")))
                        .build())
                .build();
        var application = Application.builder()
                .name(ApplicationName.of("test-application"))
                .entity(entity)
                .build();
        var generator = createGenerator(application);
        var template = generator.generateSearchTemplate(entity.getName());

        // _sort is not present
        assertThat(template.getProperties()).singleElement().satisfies(filter -> {
            assertThat(filter.getName()).isEqualTo("one~prefix");
            assertThat(filter.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
        });
    }

    @Test
    void generateSearchTemplate_noSearchFilters() {
        var entity = Entity.builder()
                .name(EntityName.of("test"))
                .table(TableName.of("test"))
                .pathSegment(PathSegmentName.of("test"))
                .linkName(LinkName.of("test"))
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("one"))
                        .column(ColumnName.of("one"))
                        .type(Type.TEXT)
                        .build())
                .attribute(SimpleAttribute.builder()
                        .name(AttributeName.of("two"))
                        .column(ColumnName.of("two"))
                        .type(Type.TEXT)
                        .build())
                .sortableField(SortableField.builder()
                        .name(SortableName.of("one"))
                        .propertyPath(PropertyPath.toAttribute(AttributeName.of("one")))
                        .build())
                .build();
        var application = Application.builder()
                .name(ApplicationName.of("test-application"))
                .entity(entity)
                .build();
        var generator = createGenerator(application);
        var template = generator.generateSearchTemplate(entity.getName());

        // only _sort is present
        assertThat(template.getProperties()).singleElement().satisfies(sort -> {
            assertThat(sort.getName()).isEqualTo(EncodedCursorPaginationHandlerMethodArgumentResolver.SORT_NAME);
            assertThat(sort.getType()).isEqualTo(HtmlInputType.TEXT_VALUE);
        });
    }

    @Test
    void generateRelationTemplate_oneToOne() {
        var relationLink = "/invoices/%s/previous-invoice".formatted(ENTITY_ID);
        var templates = generator.generateRelationTemplates(RelationIdentity.forRelation(
                ModelTestFixtures.INVOICE.getName(),
                ENTITY_ID,
                ModelTestFixtures.INVOICE_PREVIOUS.getSourceEndPoint().getName()
        ));

        assertThat(templates).satisfiesExactlyInAnyOrder(
                setPrevious -> {
                    assertThat(setPrevious.getKey()).isEqualTo("set-previous_invoice");
                    assertThat(setPrevious.getHttpMethod()).isEqualTo(HttpMethod.PUT);
                    assertThat(setPrevious.getTarget()).isEqualTo(relationLink);
                    assertThat(setPrevious.getContentType()).hasToString("text/uri-list");
                    assertThat(setPrevious.getProperties()).singleElement().satisfies(property -> {
                        assertThat(property.getName()).isEqualTo("previous_invoice");
                        assertThat(property.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                        assertThat(property.getOptions()).isInstanceOfSatisfying(HalFormsOptions.Remote.class, options -> {
                            assertThat(options.getLink().getHref()).isEqualTo("/invoices");
                            assertThat(options.getMinItems()).isZero();
                            assertThat(options.getMaxItems()).isOne();
                        });
                    });
                },
                clearPrevious -> {
                    assertThat(clearPrevious.getKey()).isEqualTo("clear-previous_invoice");
                    assertThat(clearPrevious.getHttpMethod()).isEqualTo(HttpMethod.DELETE);
                    assertThat(clearPrevious.getTarget()).isEqualTo(relationLink);
                    assertThat(clearPrevious.getProperties()).isEmpty();
                }
        );
    }

    @Test
    void generateRelationTemplate_manyToOne() {
        var relationLink = "/invoices/%s/customer".formatted(ENTITY_ID);
        var templates = generator.generateRelationTemplates(RelationIdentity.forRelation(
                ModelTestFixtures.INVOICE.getName(),
                ENTITY_ID,
                ModelTestFixtures.INVOICE_CUSTOMER.getSourceEndPoint().getName()
        ));

        assertThat(templates).singleElement().satisfies(
                setCustomer -> {
                    assertThat(setCustomer.getKey()).isEqualTo("set-customer");
                    assertThat(setCustomer.getHttpMethod()).isEqualTo(HttpMethod.PUT);
                    assertThat(setCustomer.getTarget()).isEqualTo(relationLink);
                    assertThat(setCustomer.getContentType()).hasToString("text/uri-list");
                    assertThat(setCustomer.getProperties()).singleElement().satisfies(property -> {
                        assertThat(property.getName()).isEqualTo("customer");
                        assertThat(property.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                        assertThat(property.isRequired()).isTrue();
                        assertThat(property.getOptions()).isInstanceOfSatisfying(HalFormsOptions.Remote.class, options -> {
                            assertThat(options.getLink().getHref()).isEqualTo("/persons");
                            assertThat(options.getMinItems()).isOne();
                            assertThat(options.getMaxItems()).isOne();
                        });
                    });
                }
        );
    }

    @Test
    void generateRelationTemplate_oneToMany() {
        var relationLink = "/persons/%s/invoices".formatted(ENTITY_ID);
        var templates = generator.generateRelationTemplates(RelationIdentity.forRelation(
                ModelTestFixtures.PERSON.getName(),
                ENTITY_ID,
                ModelTestFixtures.PERSON_INVOICES.getSourceEndPoint().getName()
        ));

        assertThat(templates).singleElement().satisfies(
                addInvoices -> {
                    assertThat(addInvoices.getKey()).isEqualTo("add-invoices");
                    assertThat(addInvoices.getHttpMethod()).isEqualTo(HttpMethod.POST);
                    assertThat(addInvoices.getTarget()).isEqualTo(relationLink);
                    assertThat(addInvoices.getContentType()).hasToString("text/uri-list");
                    assertThat(addInvoices.getProperties()).singleElement().satisfies(property -> {
                        assertThat(property.getName()).isEqualTo("invoices");
                        assertThat(property.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                        assertThat(property.getOptions()).isInstanceOfSatisfying(HalFormsOptions.Remote.class, options -> {
                            assertThat(options.getLink().getHref()).isEqualTo("/invoices");
                            assertThat(options.getMinItems()).isZero();
                            assertThat(options.getMaxItems()).isNull();
                        });
                    });
                }
        );
    }

    @Test
    void generateRelationTemplate_manyToMany() {
        var relationLink = "/invoices/%s/products".formatted(ENTITY_ID);
        var templates = generator.generateRelationTemplates(RelationIdentity.forRelation(
                ModelTestFixtures.INVOICE.getName(),
                ENTITY_ID,
                ModelTestFixtures.INVOICE_PRODUCTS.getSourceEndPoint().getName()
        ));

        assertThat(templates).satisfiesExactlyInAnyOrder(
                addProducts -> {
                    assertThat(addProducts.getKey()).isEqualTo("add-products");
                    assertThat(addProducts.getHttpMethod()).isEqualTo(HttpMethod.POST);
                    assertThat(addProducts.getTarget()).isEqualTo(relationLink);
                    assertThat(addProducts.getContentType()).hasToString("text/uri-list");
                    assertThat(addProducts.getProperties()).singleElement().satisfies(property -> {
                        assertThat(property.getName()).isEqualTo("products");
                        assertThat(property.getType()).isEqualTo(HtmlInputType.URL_VALUE);
                        assertThat(property.getOptions()).isInstanceOfSatisfying(HalFormsOptions.Remote.class, options -> {
                            assertThat(options.getLink().getHref()).isEqualTo("/products");
                            assertThat(options.getMinItems()).isZero();
                            assertThat(options.getMaxItems()).isNull();
                        });
                    });
                },
                clearProducts -> {
                    assertThat(clearProducts.getKey()).isEqualTo("clear-products");
                    assertThat(clearProducts.getHttpMethod()).isEqualTo(HttpMethod.DELETE);
                    assertThat(clearProducts.getTarget()).isEqualTo(relationLink);
                    assertThat(clearProducts.getProperties()).isEmpty();
                }
        );
    }

    @Test
    void generateContentTemplates() {
        var templates = generator.generateContentTemplates(ModelTestFixtures.INVOICE, ModelTestFixtures.INVOICE_CONTENT);

        assertThat(templates).isEmpty();
    }

    @Test
    void generateItemTemplatesFollowsThePermittedActions() {
        assertThat(keys(generator.generateItemTemplates(ModelTestFixtures.INVOICE.getName(), ContentPresence.ALWAYS,
                ItemTemplateActions.restrictedTo(Set.of("item:update")))))
                .containsExactly("default");
        assertThat(keys(generator.generateItemTemplates(ModelTestFixtures.INVOICE.getName(), ContentPresence.ALWAYS,
                ItemTemplateActions.restrictedTo(Set.of("item:delete")))))
                .containsExactly("delete");
        assertThat(generator.generateItemTemplates(ModelTestFixtures.INVOICE.getName(), ContentPresence.ALWAYS,
                ItemTemplateActions.restrictedTo(Set.of())))
                .isEmpty();
        assertThat(keys(generator.generateItemTemplates(ModelTestFixtures.INVOICE.getName(), ContentPresence.ALWAYS,
                ItemTemplateActions.unrestricted())))
                .containsExactly("default", "delete");
    }

    @Test
    void generateRelationTemplatesGatesAddAndClearIndependently() {
        var identity = RelationIdentity.forRelation(
                ModelTestFixtures.INVOICE.getName(),
                ENTITY_ID,
                ModelTestFixtures.INVOICE_PRODUCTS.getSourceEndPoint().getName()
        );

        assertThat(keys(generator.generateRelationTemplates(identity,
                ItemTemplateActions.restrictedTo(Set.of("relation:add:products")))))
                .containsExactly("add-products");
        assertThat(keys(generator.generateRelationTemplates(identity,
                ItemTemplateActions.restrictedTo(Set.of("relation:clear:products")))))
                .containsExactly("clear-products");
        assertThat(generator.generateRelationTemplates(identity, ItemTemplateActions.restrictedTo(Set.of())))
                .isEmpty();
    }

    @Test
    void generateRelationTemplatesKeepsRequiredRelationsWhenOnlyClearIsPermitted() {
        var identity = RelationIdentity.forRelation(
                ModelTestFixtures.INVOICE.getName(),
                ENTITY_ID,
                ModelTestFixtures.INVOICE_CUSTOMER.getSourceEndPoint().getName()
        );

        assertThat(keys(generator.generateRelationTemplates(identity,
                ItemTemplateActions.restrictedTo(Set.of("relation:clear:customer", "relation:set:customer")))))
                .containsExactly("set-customer");
        assertThat(generator.generateRelationTemplates(identity,
                ItemTemplateActions.restrictedTo(Set.of("relation:clear:customer"))))
                .isEmpty();
    }

    private static List<String> keys(List<HalFormsTemplate> templates) {
        return templates.stream().map(HalFormsTemplate::getKey).toList();
    }
}
