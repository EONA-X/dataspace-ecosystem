package org.eclipse.edc.issuerservice;


import org.eclipse.dse.spi.issuerservice.DomainAttestationStore;
import org.eclipse.edc.issuerservice.defaults.InMemoryDomainAttestationStore;
import org.eclipse.edc.runtime.metamodel.annotation.Extension;
import org.eclipse.edc.runtime.metamodel.annotation.Inject;
import org.eclipse.edc.runtime.metamodel.annotation.Provider;
import org.eclipse.edc.spi.query.CriterionOperatorRegistry;
import org.eclipse.edc.spi.system.ServiceExtension;


@Extension(value = DomainIssuerServiceDefaultServicesExtension.EXTENSION_NAME)
public class DomainIssuerServiceDefaultServicesExtension implements ServiceExtension {
    public static final String EXTENSION_NAME = "Domain Issuer Service Default Services";
    @Inject
    private CriterionOperatorRegistry criterionOperatorRegistry;

    @Override
    public String name() {
        return EXTENSION_NAME;
    }

    @Provider(isDefault = true)
    public DomainAttestationStore attestationStore() {
        return new InMemoryDomainAttestationStore(criterionOperatorRegistry);
    }

}
